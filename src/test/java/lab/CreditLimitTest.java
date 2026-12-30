package lab;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@EnabledIfSystemProperty(named = "lab.creditLimit", matches = "true")
@Import(CreditLimitTest.Trace.class)
class CreditLimitTest {
    @Autowired EnrollmentService service;
    @Autowired JdbcTemplate db;
    @Autowired TransactionTemplate tx;
    @Autowired Trace trace;
    private final boolean sameCourse = Boolean.getBoolean("lab.sameCourse");

    @Test
    void checkCreditsAndSeats() throws Exception {
        prepare();
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = CompletableFuture.supplyAsync(() -> apply("A", 101, 1), pool);
            a.whenComplete((v, e) -> trace.inserted.completeExceptionally(
                    e == null ? new AssertionError("A가 저장 전에 종료됐다.") : e));
            try {
                trace.inserted.get(10, TimeUnit.SECONDS);
                var b = pool.submit(() -> apply("B", sameCourse ? 102 : 101, sameCourse ? 1 : 2));
                observe(b);
                System.out.println("A 재개");
                trace.release.complete(null);
                boolean first = a.get(10, TimeUnit.SECONDS);
                boolean second = b.get(10, TimeUnit.SECONDS);
                verify(first, second);
            } finally {
                trace.release.completeExceptionally(new IllegalStateException("관찰 중단"));
            }
        }
    }

    // 이 트랜잭션은 초기 데이터만 준비한다. 각 신청의 경계는 서비스가 정한다.
    private void prepare() {
        tx.executeWithoutResult(status -> {
            assertThat(db.queryForList("select id from course order by id", Long.class))
                    .as("실행 전에 ./gradlew resetLab").containsExactly(1L);
            assertThat(db.queryForObject("select count(*) from enrollment", Integer.class)).isZero();
            assertThat(remaining(1)).isOne();
            db.update("insert into course(id,remaining) values (2,1)");
            for (int id = 11; id <= 15; id++) {
                db.update("insert into course(id,remaining) values (?,0)", id);
                db.update("insert into enrollment(course_id,student_id) values (?,101),(?,102)", id, id);
            }
        });
        System.out.println("초기 101·102 각 15학점 · 강좌 1·2 각 3학점, 잔여석 각 1");
    }

    private boolean apply(String name, long student, long course) {
        Thread.currentThread().setName(name);
        System.out.printf("%s · 학생 %d · 강좌 %d%n", name, student, course);
        boolean accepted = service.enrollWithinCreditLimit(course, student);
        System.out.printf("%s · 트랜잭션 종료 · 반환 %s%n", name, accepted);
        return accepted;
    }

    private void observe(Future<Boolean> b) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        String last = null;
        while (System.nanoTime() < deadline) {
            if (b.isDone()) {
                System.out.printf("A 정지 중 · B 종료 · 반환 %s%n", b.get());
                return;
            }
            String sql = db.query("show full processlist", rs -> {
                while (rs.next()) {
                    if (rs.getLong("Id") == trace.bId) return rs.getString("Info");
                }
                return null;
            });
            if (sql != null && sql.equals(last)) {
                System.out.printf("A 정지 중 · B 연속 관찰 SQL · %s%n", sql);
                return;
            }
            last = sql;
            Thread.sleep(100);
        }
        throw new AssertionError("B의 종료 또는 실행 중인 SQL을 확인하지 못했다.");
    }

    private int remaining(int course) {
        return db.queryForObject("select remaining from course where id=?", Integer.class, course);
    }

    private List<Long> roster(int course) {
        return db.queryForList("select student_id from enrollment where course_id=? order by id",
                Long.class, course);
    }

    private int credits(int student) {
        return db.queryForObject("select count(*) * 3 from enrollment where student_id=?", Integer.class, student);
    }

    private void verify(boolean first, boolean second) {
        int total = credits(101);
        int other = credits(102);
        System.out.printf("최종 학점 · 학생 101 = %d · 학생 102 = %d%n", total, other);
        for (int id : List.of(1, 2)) {
            System.out.printf("강좌 %d · 잔여석 %d · 명단 %s%n", id, remaining(id), roster(id));
        }
        assertThat(total).as("학생 101의 학점 상한").isLessThanOrEqualTo(18);
        assertThat(first).as("먼저 신청한 A").isTrue();
        assertThat(second).as("B").isFalse();
        assertThat(total).isEqualTo(18);
        assertThat(other).isEqualTo(15);
        assertThat(roster(1)).containsExactly(101L);
        assertThat(remaining(1)).isZero();
        assertThat(roster(2)).isEmpty();
        assertThat(remaining(2)).isOne();
    }

    // 신청 트랜잭션 안에서만 관찰한다. 일반 테이블 조회를 추가하면 스냅샷이 바뀔 수 있다.
    @Aspect
    static class Trace {
        @Autowired JdbcTemplate db;
        final CompletableFuture<Void> inserted = new CompletableFuture<>();
        final CompletableFuture<Void> release = new CompletableFuture<>();
        volatile long bId;

        @Around("execution(* lab.*Repository.findForEnrollmentById(..)) || "
                + "execution(* lab.EnrollmentRepository.countByStudentId(..)) || "
                + "execution(* org.springframework.data.repository.CrudRepository+.save(..))")
        public Object log(ProceedingJoinPoint call) throws Throwable {
            String name = Thread.currentThread().getName();
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .as("신청 트랜잭션").isTrue();
            var session = db.queryForMap("select connection_id() as cid, @@transaction_isolation as iso");
            long id = ((Number) session.get("cid")).longValue();
            if (name.equals("B")) bId = id;
            String method = call.getSignature().getName();
            System.out.printf("%s(%d) · %s · %s 시작%n", name, id, session.get("iso"), method);
            Object result = call.proceed();
            if (method.equals("countByStudentId")) {
                System.out.printf("%s · 검사 시점 %d학점%n", name, (Long) result * 3);
            } else if (method.equals("save") && name.equals("A")) {
                System.out.println("A · INSERT 후 커밋 전 정지");
                inserted.complete(null);
                release.get(20, TimeUnit.SECONDS);
            } else if (method.equals("findForEnrollmentById")) {
                System.out.printf("%s · %s 잠금 조회 반환%n", name, call.getSignature().getDeclaringTypeName());
            }
            return result;
        }
    }
}
