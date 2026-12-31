package optimistic;

import optimistic.SeatModel.Course;
import optimistic.SeatModel.Enrollment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

interface Courses extends JpaRepository<Course, Long> {}
interface Enrollments extends JpaRepository<Enrollment, Long> {}

@EnabledIfSystemProperty(named = "lab.optimisticSeat", matches = "true")
@SpringBootTest(classes = OptimisticSeatTest.Config.class, properties = {
        "spring.sql.init.mode=always", "spring.sql.init.schema-locations=classpath:seat-schema.sql,classpath:seat07.sql",
        "spring.jpa.show-sql=false", "logging.level.org.hibernate.SQL=DEBUG",
        "logging.pattern.console=[%thread] %msg%n"
})
class OptimisticSeatTest {
    // 07과 08의 실습용 설정이다.
    @Configuration
    @EnableAutoConfiguration
    static class Config {}

    @Autowired Courses courses;
    @Autowired Enrollments enrollments;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate db;

    // 02와 같은 신청 순서. 일반 조회 후 두 요청의 진행 시점만 제어한다.
    private boolean enroll(long studentId) {
        Course course = courses.findById(1L).orElseThrow();
        afterRead(studentId, course);
        if (course.remaining == 0) return false;

        course.remaining--;
        log("flush 시작");
        courses.flush();
        log("flush 완료 · 신청 저장 시작");
        enrollments.save(new Enrollment(course.id, studentId));
        log("신청 저장 완료");
        return true;
    }

    private final CompletableFuture<Long> aRead = new CompletableFuture<>();
    private final CompletableFuture<Long> bRead = new CompletableFuture<>();
    private final CompletableFuture<Void> aCommitted = new CompletableFuture<>();

    private void afterRead(long studentId, Course course) {
        long id = db.queryForObject("select connection_id()", Long.class);
        log("연결 %d · 조회 반환 · 잔여석 %d · version %d".formatted(id, course.remaining, course.version));
        if (studentId == 101) {
            aRead.complete(id);
            bRead.orTimeout(10, TimeUnit.SECONDS).join();
        } else {
            bRead.complete(id);
            // B는 조회한 객체를 그대로 들고 A의 커밋까지 실험 코드에서 기다린다.
            aCommitted.orTimeout(10, TimeUnit.SECONDS).join();
            log("실험 대기 종료 · 신청 재개");
        }
    }

    @Test
    void lastSeat() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> apply(101));
            long first = aRead.get(10, TimeUnit.SECONDS);
            var b = pool.submit(() -> apply(102));
            String resultA = a.get(20, TimeUnit.SECONDS);
            String resultB = b.get(20, TimeUnit.SECONDS);
            assertThat(bRead.join()).isNotEqualTo(first);

            var row = db.queryForMap("select remaining, version from course_07 where id=1");
            var ids = db.queryForList("select student_id from enrollment_07 where course_id=1 order by id", Long.class);
            System.out.printf("결과 · A %s · B %s · %s · 신청 명단 %s%n", resultA, resultB, row, ids);
            assertThat(resultA).isEqualTo("COMMIT(true)");
            assertThat(row.get("remaining")).isEqualTo(0);
            assertThat(ids).as("마지막 한 자리 · 커밋된 신청 명단").containsExactly(101L);
            assertThat(resultB).as("B의 트랜잭션 결과").isEqualTo("ROLLBACK");
        }
    }

    private String apply(long studentId) {
        Thread.currentThread().setName(studentId == 101 ? "A 101" : "B 102");
        try {
            boolean accepted = tx.execute(status -> enroll(studentId));
            log("COMMIT 완료 · 반환 " + accepted);
            if (studentId == 101) aCommitted.complete(null);
            return "COMMIT(" + accepted + ")";
        } catch (RuntimeException failure) {
            if (studentId == 101) {
                aRead.completeExceptionally(failure);
                aCommitted.completeExceptionally(failure);
            } else {
                bRead.completeExceptionally(failure);
                if (failure instanceof OptimisticLockingFailureException conflict) {
                    log("ROLLBACK · " + conflict.getClass().getSimpleName()
                            + " · 원인 " + conflict.getMostSpecificCause().getClass().getSimpleName());
                    return "ROLLBACK";
                }
            }
            throw failure;
        }
    }

    private static void log(String message) {
        System.out.printf("[%s] %s%n", Thread.currentThread().getName(), message);
    }
}
