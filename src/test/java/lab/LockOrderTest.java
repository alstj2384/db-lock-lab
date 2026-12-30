package lab;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@EnabledIfSystemProperty(named = "lab.lockOrder", matches = "true")
class LockOrderTest {
    @Autowired CourseRepository courses;
    @Autowired StudentRepository students;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate db;

    // 같은 강좌와 학생에 대해 05의 잠금 조회만 실행한다. 신청 데이터는 바꾸지 않는다.
    private void requestA() {
        lockCourse();
        firstLock.complete(null);
        resumeA.orTimeout(15, TimeUnit.SECONDS).join();
        lockStudent();
    }

    // TODO 06 · 먼저 그대로 실행한다. 두 번째 실험에서는 B의 두 줄 순서만 바꾼다.
    private void requestB() {
        lockCourse();
        lockStudent();
    }

    private void lockCourse() {
        log("강좌 1 잠금 요청");
        courses.findForEnrollmentById(1L).orElseThrow();
        log("강좌 1 잠금 획득");
    }

    private void lockStudent() {
        log("학생 101 잠금 요청");
        students.findForEnrollmentById(101L).orElseThrow();
        log("학생 101 잠금 획득");
    }

    private final CompletableFuture<Void> firstLock = new CompletableFuture<>();
    private final CompletableFuture<Void> resumeA = new CompletableFuture<>();
    private final CompletableFuture<Long> bConnection = new CompletableFuture<>();

    @Test
    void observeOrder() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = CompletableFuture.supplyAsync(() -> runRequest("A", this::requestA), pool);
            a.whenComplete((result, error) -> {
                if (error != null) firstLock.completeExceptionally(error);
            });
            try {
                firstLock.get(10, TimeUnit.SECONDS);
                var b = pool.submit(() -> runRequest("B", this::requestB));
                observeB(bConnection.get(5, TimeUnit.SECONDS), b);
                System.out.println("A 재개");
                resumeA.complete(null);
                var outcomeA = a.get(10, TimeUnit.SECONDS);
                var outcomeB = b.get(10, TimeUnit.SECONDS);
                System.out.printf("결과 · A %s · B %s%n", outcomeA, outcomeB);
                assertThat(outcomeA == Outcome.COMMIT || outcomeB == Outcome.COMMIT).isTrue();
            } finally {
                resumeA.completeExceptionally(new IllegalStateException("관찰 중단"));
            }
        }
    }

    private enum Outcome { COMMIT, ROLLBACK_1213 }

    private Outcome runRequest(String name, Runnable request) {
        Thread.currentThread().setName(name);
        try {
            tx.executeWithoutResult(status -> {
                long id = db.queryForObject("select connection_id()", Long.class);
                log("MySQL 연결 " + id);
                if (name.equals("B")) bConnection.complete(id);
                request.run();
            });
            log("COMMIT 완료");
            return Outcome.COMMIT;
        } catch (RuntimeException error) {
            if (name.equals("B")) bConnection.completeExceptionally(error);
            for (Throwable cause = error; cause != null; cause = cause.getCause()) {
                if (cause instanceof SQLException sql) {
                    log("MySQL " + sql.getErrorCode() + " · SQLSTATE " + sql.getSQLState()
                            + " · " + sql.getMessage());
                    if (sql.getErrorCode() == 1213) return Outcome.ROLLBACK_1213;
                }
            }
            throw error;
        }
    }

    // B는 첫 조회부터 기다릴 수도 있다. B가 락을 얻었다는 신호를 요구하지 않는다.
    private void observeB(long id, Future<Outcome> b) throws Exception {
        String previous = null;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (b.isDone()) throw new AssertionError("B가 관찰 전에 종료됨 · " + b.get());
            String sql = db.query("show full processlist", rs -> {
                while (rs.next()) {
                    if (rs.getLong("Id") == id) return rs.getString("Info");
                }
                return null;
            });
            if (sql != null && sql.equals(previous) && sql.contains("for update")) {
                System.out.println("A 정지 중 · B 연속 관찰 SQL · " + sql);
                return;
            }
            previous = sql;
            Thread.sleep(80);
        }
        throw new AssertionError("B의 잠금 조회를 관찰하지 못했다.");
    }

    private void log(String message) {
        System.out.println(Thread.currentThread().getName() + " · " + message);
    }
}
