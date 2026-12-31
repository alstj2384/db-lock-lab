package twoservers;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.lang.management.ManagementFactory;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@Component
class Observation {
    private final JdbcTemplate db;
    private final CountDownLatch resume = new CountDownLatch(1);
    private volatile Thread first, second;
    private volatile long secondConnection;
    private volatile boolean paused;

    Observation(JdbcTemplate db) { this.db = db; }

    void entered(long id) {
        if (id == 101) first = Thread.currentThread();
        else second = Thread.currentThread();
        System.out.println("학생 " + id + " · 요청 도착");
    }

    void beforeRead(long id) {
        long connection = db.queryForObject("select connection_id()", Long.class);
        if (id == 102) secondConnection = connection;
        System.out.println("학생 " + id + " · MySQL 연결 " + connection + " · 강좌 조회 시작");
    }

    void afterRead(long id, int remaining) {
        System.out.println("학생 " + id + " · 조회 반환 · 잔여석 " + remaining);
        if (id != 101) return;
        paused = true;
        try {
            if (!resume.await(25, TimeUnit.SECONDS)) throw new IllegalStateException("101 재개 신호 없음");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    boolean paused() { return paused; }
    void resume() { resume.countDown(); }

    // 짧은 지연만 보고 락 대기로 판정하지 않는다. 101이 멈춘 동안만 관찰한다.
    String evidence() {
        Thread b = second;
        if (b == null) return "";
        var info = ManagementFactory.getThreadMXBean().getThreadInfo(b.threadId());
        if (first != null && info != null && info.getThreadState() == Thread.State.BLOCKED
                && info.getLockOwnerId() == first.threadId()) {
            return "102 · JVM 모니터 대기 (BLOCKED) · 소유 스레드 101";
        }
        long id = secondConnection;
        if (id == 0) return "";
        return db.query("show full processlist", rs -> {
            while (rs.next()) {
                if (rs.getLong("Id") != id) continue;
                String sql = rs.getString("Info");
                if (sql != null && sql.contains("course_10")
                        && sql.toLowerCase(Locale.ROOT).contains("for update")) {
                    return "102 · MySQL 연결 " + id + "에서 실행 중 · " + sql;
                }
            }
            return "";
        });
    }
}
