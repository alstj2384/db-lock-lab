package lease;

import org.redisson.api.RLock;
import org.springframework.stereotype.Component;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

// 한 JVM에 신청 요청 하나. 소유 여부는 HTTP 관찰 스레드가 아닌 실제 신청 스레드에서 측정한다.
@Component
class Pause {
    private final CountDownLatch gate = new CountDownLatch(1);
    private volatile String snapshot = "";

    void afterRead(RLock lock, int remaining) {
        if (!lock.isHeldByCurrentThread()) throw new IllegalStateException("조회 전에 이미 잠금 소실");
        waitForResume(lock, "조회 직후 · remaining=" + remaining + " · 소유 true");
    }

    void beforeCommit(RLock lock) {
        waitForResume(lock, "flush 후 직접 해제 · 커밋 전 · 소유 " + lock.isHeldByCurrentThread());
    }

    String snapshot() { return snapshot; }
    void resume() { gate.countDown(); }

    private void waitForResume(RLock lock, String state) {
        snapshot = state;
        try {
            if (!gate.await(25, TimeUnit.SECONDS)) throw new IllegalStateException("재개 시간 초과");
            System.out.println("재개 직후 · 현재 스레드 소유 " + lock.isHeldByCurrentThread());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } finally {
            snapshot = "";
        }
    }
}
