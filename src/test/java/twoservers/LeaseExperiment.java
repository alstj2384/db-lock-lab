package twoservers;

import lease.LeaseServer;
import twoservers.TwoServers.Node;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

// 한 실행기가 두 서버의 응답을 확인하고 다음 동작을 허용한다. 서버별 로그 출력 순서에 의존하지 않는다.
public class LeaseExperiment {
    public static void main(String[] args) throws Exception {
        boolean early = Boolean.parseBoolean(args[1]);
        try (var a = new Node("A", LeaseServer.class, "A", args[0], args[1]);
             var b = new Node("B", LeaseServer.class, "B", args[0], args[1])) {
            if (a.process.pid() == b.process.pid() || !a.post("/db").equals(b.post("/db"))) {
                throw new IllegalStateException("두 JVM과 같은 MySQL이 필요합니다.");
            }
            a.post("/probe");
            System.out.println("두 JVM · 동일한 MySQL · " + b.post("/verify"));
            System.out.printf("조건 · %s · %s%n", early ? "커밋 전 직접 해제" : "A의 3초 만료",
                    Boolean.parseBoolean(args[0]) ? "조건부 UPDATE" : "JPA 변경 감지");
            a.post("/prepare");
            System.out.println("시작 · " + a.post("/state"));
            var first = a.send("/enroll");
            try {
                System.out.println("① A 정지 · " + paused(a, first));
                if (early) {
                    if (!b.post("/ttl").equals("-2")) throw new IllegalStateException("직접 해제 미확인");
                    System.out.println("② B에서 키 없음 확인 · A 커밋 전");
                } else {
                    awaitExpiry(b);
                }
                if (first.isDone()) throw new IllegalStateException("A 조기 종료 " + first.join());
                var second = b.send("/enroll");
                if (early) {
                    System.out.println("③ A 커밋 전 · B 정지 · " + paused(b, second));
                    a.post("/resume");
                    System.out.println("④ A 응답 " + first.join() + " · B 재개");
                    b.post("/resume");
                } else {
                    System.out.println("③ A 정지 중 · B 응답 " + second.join() + " · 별도 연결 " + b.post("/state"));
                    if (a.post("/paused").isBlank()) throw new IllegalStateException("A 정지 확인 실패");
                    System.out.println("④ A 재개");
                    a.post("/resume");
                }
                System.out.println("⑤ A 응답 " + first.join() + " · B 응답 " + second.join());
                String state = a.post("/state");
                if (!state.equals(b.post("/state"))) throw new IllegalStateException("서버별 조회 불일치");
                System.out.println("⑥ 최종 · " + state);
            } finally {
                try { a.post("/resume"); } finally { b.post("/resume"); }
            }
        }
    }

    private static String paused(Node node, CompletableFuture<String> result) throws Exception {
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (System.nanoTime() < limit) {
            if (result.isDone()) throw new IllegalStateException(node.name + " 조기 종료 " + result.join());
            String state = node.post("/paused");
            if (!state.isBlank()) return state;
            Thread.sleep(25);
        }
        throw new TimeoutException(node.name + " 정지 확인 실패");
    }

    private static void awaitExpiry(Node observer) throws Exception {
        long ttl = Long.parseLong(observer.post("/ttl"));
        if (ttl <= 0) throw new IllegalStateException("A의 만료 전 TTL 관찰 실패 · 다시 실행해 주세요");
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (System.nanoTime() < limit) {
            Thread.sleep(40);
            if (observer.post("/ttl").equals("-2")) {
                System.out.printf("② B에서 lab12:1 TTL %d ms → -2 (키 없음) 확인 · A 정지 중%n", ttl);
                return;
            }
        }
        throw new TimeoutException("키 만료 미확인");
    }
}
