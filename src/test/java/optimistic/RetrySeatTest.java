package optimistic;

import optimistic.SeatModel.Course;
import optimistic.SeatModel.Enrollment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfSystemProperty(named = "lab.retrySeat", matches = "true")
@SpringBootTest(classes = OptimisticSeatTest.Config.class, properties = {
        "spring.sql.init.mode=always", "spring.sql.init.schema-locations=classpath:seat-schema.sql",
        "spring.jpa.show-sql=false", "logging.level.org.hibernate.SQL=DEBUG",
        "logging.pattern.console=[%thread] %msg%n"
})
class RetrySeatTest {
    // TODO 08 · 어떤 경우에 다시 시도하고, 언제 멈출까? 시도 횟수에 한도를 두자.
    // request.attempt() 한 번은 새 트랜잭션 하나다. 실패한 트랜잭션의 예외는 밖으로 전달된다.
    private boolean enrollWithRetry(Request request) {
        int retry = 0;
        while(retry < 4) {
            try {
                // 정상 응답이 수행되면(true or false) return한다.
                return request.attempt();
            } catch (OptimisticLockingFailureException e) {
                retry++;
            }
        }
        throw new OptimisticLockingFailureException("충돌 발생");
    }

    @Autowired Courses courses;
    @Autowired Enrollments enrollments;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate db;

    private static final long COURSE_ID = 8L;
    private final int seats = Integer.parseInt(System.getProperty("lab.seats", "2"));
    private final boolean baseline = Boolean.getBoolean("lab.baseline");
    private final CompletableFuture<Void> aRead = new CompletableFuture<>();
    private final CompletableFuture<Void> bRead = new CompletableFuture<>();
    private final CompletableFuture<Void> aCommitted = new CompletableFuture<>();

    private class Request {
        private final long studentId;
        private int attempts;

        Request(long studentId) {
            this.studentId = studentId;
        }

        boolean attempt() {
            attempts++;
            // 바깥 트랜잭션이 없으므로 매번 새 트랜잭션과 영속성 컨텍스트에서 시작한다.
            try {
                boolean accepted = tx.execute(status -> enroll());
                log("COMMIT · 반환 " + accepted);
                if (studentId == 101) aCommitted.complete(null);
                return accepted;
            } catch (OptimisticLockingFailureException conflict) {
                log("ROLLBACK · " + conflict.getClass().getSimpleName());
                throw conflict;
            }
        }

        private boolean enroll() {
            Course course = courses.findById(COURSE_ID).orElseThrow();
            log("조회 · 잔여석 %d · version %d".formatted(course.remaining, course.version));
            if (attempts == 1) coordinateFirstReads();
            if (course.remaining == 0) return false;

            course.remaining--;
            courses.flush();
            enrollments.save(new Enrollment(course.id, studentId));
            return true;
        }

        // 07과 같은 순서를 첫 시도에만 강제한다.
        private void coordinateFirstReads() {
            if (studentId == 101) {
                aRead.complete(null);
                bRead.orTimeout(10, TimeUnit.SECONDS).join();
            } else {
                bRead.complete(null);
                aCommitted.orTimeout(10, TimeUnit.SECONDS).join();
            }
        }

        private String run() {
            Thread.currentThread().setName(studentId == 101 ? "A 101" : "B 102");
            try {
                boolean accepted = baseline ? attempt() : enrollWithRetry(this);
                return accepted ? "성공" : "마감";
            } catch (OptimisticLockingFailureException conflict) {
                return "버전 충돌";
            }
        }

        private void log(String message) {
            System.out.printf("[%s] %d차 · %s%n", Thread.currentThread().getName(), attempts, message);
        }
    }

    // -PcheckLimit 전용. DB 갱신 없이 매 시도에서 버전 충돌이 난 상황을 재현한다.
    @Test
    @EnabledIfSystemProperty(named = "lab.checkLimit", matches = "true")
    void repeatedConflicts() {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        Request request = new Request(102) {
            @Override boolean attempt() {
                int number = calls.incrementAndGet();
                if (number > 6) throw new AssertionError("최초 1회 + 재시도 5회 초과");
                throw new OptimisticLockingFailureException("충돌 " + number);
            }
        };

        String result = request.run();
        System.out.printf("모의 충돌 · 총 %d회 시도 · 최종 응답 %s%n", calls.get(), result);
        assertThat(result).as("충돌 한도 소진 시 응답").isEqualTo("버전 충돌");
        assertThat(calls.get()).as("최초 1회 + 재시도 5회").isEqualTo(6);
    }

    @Test
    void compareRequests() throws Exception {
        assertThat(seats).as("-Pseats는 1 또는 2").isIn(1, 2);
        tx.executeWithoutResult(status -> {
            db.update("insert into student_07 (id) values (101), (102) on duplicate key update id = student_07.id");
            db.update("delete from enrollment_07 where course_id=?", COURSE_ID);
            db.update("delete from course_07 where id=?", COURSE_ID);
            db.update("insert into course_07 (id, remaining) values (?, ?)", COURSE_ID, seats);
        });
        System.out.printf("강좌 %d · 초기 %d자리 · %s%n", COURSE_ID, seats, baseline ? "한 번만 시도" : "내 구현");
        var a = new Request(101);
        var b = new Request(102);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(a::run);
            aRead.get(10, TimeUnit.SECONDS);
            var second = pool.submit(b::run);
            String resultA = first.get(20, TimeUnit.SECONDS);
            String resultB = second.get(20, TimeUnit.SECONDS);

            var row = db.queryForMap("select remaining, version from course_07 where id=?", COURSE_ID);
            var ids = db.queryForList("select student_id from enrollment_07 where course_id=? order by id",
                    Long.class, COURSE_ID);
            System.out.printf("결과 · A %s(%d회) · B %s(%d회) · %s · 신청 명단 %s%n",
                    resultA, a.attempts, resultB, b.attempts, row, ids);

            assertThat(resultA).isEqualTo("성공");
            assertThat(a.attempts).isOne();
            assertThat(row.get("remaining")).isEqualTo(seats - ids.size());
            assertThat(row.get("version")).isEqualTo((long) ids.size());
            assertThat(ids).doesNotHaveDuplicates();
            assertThat(resultB).as("B 최종 응답").isEqualTo(baseline ? "버전 충돌" : seats == 1 ? "마감" : "성공");
            assertThat(b.attempts).isEqualTo(baseline ? 1 : 2);
            if (resultB.equals("성공")) assertThat(ids).containsExactly(101L, 102L);
            else assertThat(ids).containsExactly(101L);
        }
    }
}
