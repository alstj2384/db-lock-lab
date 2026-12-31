package redislock;

import org.redisson.api.RLock;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@Component
class RedisObservation {
    private final JdbcTemplate db;
    private final CountDownLatch resume = new CountDownLatch(1);
    private volatile boolean paused;
    private volatile RLock lock;
    private volatile Thread requester;

    RedisObservation(JdbcTemplate db) { this.db = db; }

    void attempt(RLock lock, long student) {
        this.lock = lock;
        requester = Thread.currentThread();
        System.out.println("학생 " + student + " · 잠금 시도 · 키 " + lock.getName());
    }

    void beforeRead(long student) {
        RLock key = lock;
        if (key != null) {
            System.out.printf("학생 %d · 키 %s · 현재 스레드 소유 %s%n",
                    student, key.getName(), key.isHeldByCurrentThread());
        }
        long id = db.queryForObject("select connection_id()", Long.class);
        System.out.println("학생 " + student + " · MySQL 연결 " + id + " · 강좌 조회 시작");
    }

    void afterRead(long student, int remaining) {
        System.out.println("학생 " + student + " · 조회 반환 · 잔여석 " + remaining);
        if (student != 101) return;
        paused = true;
        try {
            if (!resume.await(25, TimeUnit.SECONDS)) throw new IllegalStateException("101 재개 신호 없음");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } finally {
            paused = false;
        }
    }

    boolean paused() { return paused; }
    void resume() { resume.countDown(); }

    // 응답 지연만으로 락 대기를 단정하지 않는다. B의 호출 스택과 Redis 상태를 함께 확인한다.
    String evidence() {
        Thread thread = requester;
        if (thread == null) return "";
        for (StackTraceElement frame : thread.getStackTrace()) {
            if (frame.getClassName().equals("org.redisson.RedissonLock")
                    && frame.getMethodName().equals("tryLock") && lock.isLocked()
                    && !lock.isHeldByThread(thread.threadId())) {
                return "102 · Redisson tryLock 호출 중 · 키 " + lock.getName() + " 잠김 · 102 미소유";
            }
        }
        return "";
    }

    String lockState() {
        return lock == null ? "잠금 시도 없음" : "종료 후 키 " + lock.getName() + " · 잠김 " + lock.isLocked();
    }
}
