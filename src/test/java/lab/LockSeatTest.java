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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@EnabledIfSystemProperty(named = "lab.lockSeat", matches = "true")
@Import(LockSeatTest.PauseAfterRead.class)
class LockSeatTest {
    @Autowired EnrollmentService service;
    @Autowired JdbcTemplate db;
    @Autowired TransactionTemplate tx;
    @Autowired PauseAfterRead pause;
    private final boolean rollbackA = Boolean.getBoolean("lab.rollbackA");

    @Test
    void watchSecondRequest() throws Exception {
        assertThat(remaining()).as("시작 전 잔여석 · 필요하면 ./gradlew resetLab").isOne();
        assertThat(students()).isEmpty();
        assertThat(rowBusy()).as("시작 전에 다른 세션이 강좌 1을 잠갔다").isFalse();

        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> apply(101, rollbackA));
            try {
                long aId = pause.aRead.get(10, TimeUnit.SECONDS);
                System.out.printf("A(%d) 조회 직후 정지 · UPDATE 전 · 별도 연결 일반 SELECT 잔여석 %d%n",
                        aId, remaining());
                assertThat(rowBusy()).as("B 시작 전에 강좌 1 잠금이 없다. 신청용 조회의 TODO 03과 SQL 확인").isTrue();
                System.out.println("관찰용 연결 · 강좌 1 FOR UPDATE NOWAIT 거절됨 (MySQL 3572)");
                var b = pool.submit(() -> apply(102, false));
                long bId = pause.bStarted.get(10, TimeUnit.SECONDS);
                assertThat(bId).isNotEqualTo(aId);
                String sql = activeQuery(bId);
                System.out.printf("A(%d) 정지 중 · B(%d) 실행 중인 SQL · %s%n", aId, bId, sql);
                assertThat(sql.toLowerCase()).contains("select", "course", "for update");
                assertThat(pause.bRead.isDone()).as("A 재개 전 B의 조회가 끝났는가").isFalse();
                System.out.println("A 재개 · " + (rollbackA ? "롤백" : "커밋") + " 예정");
                pause.proceed = true;
                pause.resume.countDown();

                boolean acceptedA = a.get(15, TimeUnit.SECONDS);
                boolean acceptedB = b.get(15, TimeUnit.SECONDS);
                int left = remaining();
                var ids = students();
                System.out.printf("최종 잔여석 %d · 신청 명단 %s%n", left, ids);
                assertThat(acceptedA).isTrue();
                assertThat(pause.bRead.join()).isEqualTo(rollbackA ? 1 : 0);
                assertThat(acceptedB).isEqualTo(rollbackA);
                assertThat(left).isZero();
                assertThat(ids).containsExactly(rollbackA ? 102L : 101L);
            } finally {
                pause.resume.countDown();
            }
        }
    }

    // 각 신청은 독립 트랜잭션이다. 서비스가 반환된 뒤 A만 전체 롤백할 수 있다.
    private boolean apply(long student, boolean rollback) {
        Thread.currentThread().setName(student == 101 ? "A" : "B");
        boolean accepted = tx.execute(status -> {
            long id = db.queryForObject("select connection_id()", Long.class);
            System.out.printf("%s · 학생 %d · 연결 %d%n", Thread.currentThread().getName(), student, id);
            if (student == 102) pause.bStarted.complete(id);
            boolean result = service.enroll(1L, student);
            if (rollback) status.setRollbackOnly();
            return result;
        });
        System.out.printf("학생 %d · 메서드 반환 %s · %s 완료%n",
                student, accepted, rollback ? "ROLLBACK" : "COMMIT");
        return accepted;
    }

    // 별도 연결에서 해당 행의 잠금을 즉시 시도한다. 성공해도 바로 롤백한다.
    private boolean rowBusy() {
        try {
            tx.executeWithoutResult(status -> {
                status.setRollbackOnly();
                db.queryForObject("select id from course where id = 1 for update nowait", Long.class);
            });
            return false;
        } catch (DataAccessException error) {
            if (error.getMostSpecificCause() instanceof SQLException sql && sql.getErrorCode() == 3572) return true;
            throw error;
        }
    }

    private String activeQuery(long id) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline && !pause.bRead.isDone()) {
            String sql = db.query("show full processlist", rs -> {
                while (rs.next()) {
                    if (rs.getLong("Id") == id) return rs.getString("Info");
                }
                return null;
            });
            if (sql != null && sql.toLowerCase().contains("course")) return sql;
            Thread.sleep(25);
        }
        throw new AssertionError("B의 실행 중인 강좌 조회를 확인하지 못했다. 연결 번호와 SQL을 확인한다.");
    }

    private int remaining() {
        return db.queryForObject("select remaining from course where id = 1", Integer.class);
    }

    private java.util.List<Long> students() {
        return db.queryForList("select student_id from enrollment where course_id = 1 order by id", Long.class);
    }

    @Aspect
    static class PauseAfterRead {
        @Autowired JdbcTemplate db;
        final CompletableFuture<Long> aRead = new CompletableFuture<>();
        final CompletableFuture<Long> bStarted = new CompletableFuture<>();
        final CompletableFuture<Integer> bRead = new CompletableFuture<>();
        volatile boolean proceed;
        final CountDownLatch resume = new CountDownLatch(1);

        @AfterReturning(pointcut = "execution(* lab.CourseRepository.findForEnrollmentById(..))",
                returning = "result", argNames = "result")
        public void afterRead(Optional<?> result) throws InterruptedException {
            int left = ((Course) result.orElseThrow()).getRemaining();
            String who = Thread.currentThread().getName();
            System.out.printf("%s 조회 반환 · 잔여석 %d%n", who, left);
            if ("B".equals(who)) {
                bRead.complete(left);
                return;
            }
            aRead.complete(db.queryForObject("select connection_id()", Long.class));
            if (!resume.await(15, TimeUnit.SECONDS)) throw new AssertionError("A 재개 시간 초과");
            if (!proceed) throw new AssertionError("관찰 실패로 A 롤백");
        }
    }
}
