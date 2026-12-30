package lab;

import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.Optional;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@EnabledIfSystemProperty(named = "lab.compareRows", matches = "true")
@Import(CompareRowsTest.ReadLog.class)
class CompareRowsTest {
    @Autowired EnrollmentService service;
    @Autowired JdbcTemplate db;
    @Autowired TransactionTemplate tx;

    private final String target = System.getProperty("lab.target");
    private final long courseB = Long.parseLong(System.getProperty("lab.courseB"));
    private final CompletableFuture<Long> aReady = new CompletableFuture<>();
    private final CompletableFuture<Long> bStarted = new CompletableFuture<>();
    private final CompletableFuture<Void> releaseA = new CompletableFuture<>();

    @Test
    void compareRows() throws Exception {
        assertThat(target).isIn("student", "course");
        assertThat(courseB).isIn(1L, 2L);
        assertThat(db.queryForObject("select count(*) from enrollment", Integer.class))
                .as("시작 전 명단 · 필요하면 ./gradlew resetLab").isZero();
        assertThat(remaining(1)).isOne();
        if (courseB == 2) {
            if (db.queryForObject("select count(*) from course where id=2", Integer.class) == 0) {
                db.update("insert into course(id,remaining) values (2,1)");
            }
            assertThat(remaining(2)).isOne();
        }
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> apply(101, 1));
            try {
                long aId = aReady.get(10, TimeUnit.SECONDS);
                System.out.printf("A(%d) · 신청 메서드 반환 후 커밋 직전 정지%n", aId);
                if (target.equals("student")) checkStudentLock();
                var b = pool.submit(() -> apply(102, courseB));
                long bId = bStarted.get(10, TimeUnit.SECONDS);
                assertThat(bId).isNotEqualTo(aId);
                observe(bId, b);
                System.out.println("A 재개");
                releaseA.complete(null);
                boolean acceptedA = a.get(10, TimeUnit.SECONDS);
                boolean acceptedB = b.get(10, TimeUnit.SECONDS);
                System.out.printf("커밋 후 · A 반환 %s · B 반환 %s%n", acceptedA, acceptedB);
                for (long course = 1; course <= courseB; course++) {
                    var ids = db.queryForList("select student_id from enrollment where course_id=? order by id",
                            Long.class, course);
                    System.out.printf("강좌 %d · 최종 잔여석 %d · 신청 명단 %s%n", course, remaining(course), ids);
                }
            } finally {
                releaseA.completeExceptionally(new IllegalStateException("관찰 중단으로 A 롤백"));
            }
        }
    }

    private boolean apply(long student, long course) {
        String name = student == 101 ? "A" : "B";
        Thread.currentThread().setName(name);
        return tx.execute(status -> {
            long id = db.queryForObject("select connection_id()", Long.class);
            System.out.printf("%s(%d) · 학생 %d · 강좌 %d · 먼저 잠글 대상 %s%n", name, id, student, course, target);
            if (student == 102) bStarted.complete(id);
            boolean result = target.equals("student")
                    ? service.enrollWithStudentLock(course, student)
                    : service.enroll(course, student);
            if (student == 101) {
                aReady.complete(id);
                releaseA.orTimeout(20, TimeUnit.SECONDS).join();
            }
            return result;
        });
    }

    // 외래 키 검사만으로도 학생 행에 공유 락이 생기므로 공유 락과 충돌하는지 확인한다.
    private void checkStudentLock() {
        try {
            tx.executeWithoutResult(status -> {
                status.setRollbackOnly();
                db.queryForObject("select id from student where id=101 for share nowait", Long.class);
            });
        } catch (DataAccessException e) {
            if (!(e.getMostSpecificCause() instanceof SQLException sql && sql.getErrorCode() == 3572)) throw e;
            System.out.println("관찰용 연결 · 학생 101 FOR SHARE NOWAIT 거절됨");
            return;
        }
        throw new AssertionError("학생 101의 배타 락을 확인하지 못했다. StudentRepository의 TODO 04를 확인한다.");
    }

    // 한 번 스쳐 간 SQL을 대기 중이라고 단정하지 않는다.
    private void observe(long id, Future<Boolean> b) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        String previous = null;
        while (System.nanoTime() < deadline) {
            if (b.isDone()) {
                System.out.printf("A 정지 중 · B(%d) 커밋 완료 · 반환 %s%n", id, b.get());
                return;
            }
            String sql = db.query("show full processlist", rs -> {
                while (rs.next()) {
                    if (rs.getLong("Id") == id) return rs.getString("Info");
                }
                return null;
            });
            if (sql != null && sql.equals(previous) && sql.toLowerCase().contains("course")) {
                System.out.printf("A 정지 중 · B(%d) 연속 관찰 SQL · %s%n", id, sql);
                return;
            }
            previous = sql;
            Thread.sleep(100);
        }
        throw new AssertionError("B의 완료 여부와 실행 SQL을 확인하지 못했다.");
    }

    private int remaining(long course) {
        return db.queryForObject("select remaining from course where id=?", Integer.class, course);
    }

    @Aspect
    static class ReadLog {
        @AfterReturning(pointcut = "execution(* lab.CourseRepository.findForEnrollmentById(..)) || "
                + "execution(* org.springframework.data.repository.CrudRepository+.findById(..))",
                returning = "result", argNames = "result")
        public void log(Optional<?> result) {
            if (result.orElse(null) instanceof Course course) {
                System.out.printf("%s 강좌 조회 반환 · 잔여석 %d%n", Thread.currentThread().getName(), course.getRemaining());
            }
        }
    }
}
