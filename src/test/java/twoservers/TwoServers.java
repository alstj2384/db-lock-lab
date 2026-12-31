package twoservers;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.*;

public class TwoServers {
    private static final String RUN = UUID.randomUUID().toString();

    public static void main(String[] args) throws Exception {
        boolean split = Boolean.parseBoolean(args[0]);
        boolean dbLock = Boolean.parseBoolean(args[1]);
        boolean redis = args.length > 2 && args[2].equals("redis");
        if (redis && !args[3].matches("[12]")) throw new IllegalArgumentException("courseB는 1 또는 2");
        try (var a = new Node("A", args); var b = new Node("B", args)) {
            String database = a.post("/db");
            if (a.process.pid() == b.process.pid() || !database.equals(b.post("/db"))) {
                throw new IllegalStateException("서로 다른 JVM과 같은 MySQL이 필요합니다.");
            }
            var target = split ? b : a;
            System.out.println("같은 MySQL 확인 · " + database);
            if (redis) {
                a.post("/probe");
                System.out.println(b.post("/verify"));
                System.out.printf("경로 %s · 101 → A 강좌 1, 102 → B 강좌 %s%n",
                        Boolean.parseBoolean(args[4]) ? "잠금 없음" : "Redis", args[3]);
            } else System.out.printf("경로 %s · 101 → A, 102 → %s%n", dbLock ? "DB" : "JVM", target.name);
            a.post("/prepare");
            System.out.println("시작 · " + a.post("/state"));
            var first = a.send("/enroll/101");
            try {
                long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
                while (!Boolean.parseBoolean(a.post("/paused"))) {
                    if (first.isDone()) throw new IllegalStateException("101 조기 종료 " + first.join());
                    if (System.nanoTime() > limit) throw new TimeoutException("101 조회 확인 실패");
                    Thread.sleep(20);
                }
                System.out.println("101 정지 · 조회 직후, 변경 전");
                var second = target.send("/enroll/102");
                String evidence = waitForEvidence(target, second);
                System.out.println("101 정지 중 · " + evidence);
                System.out.println("101 재개");
                a.post("/resume");
                System.out.printf("101(A) 응답 %s · 102(%s) 응답 %s%n", first.join(),target.name,second.join());
                String state = a.post("/state");
                if (!state.equals(b.post("/state"))) throw new IllegalStateException("서버별 최종 조회 불일치");
                System.out.println("최종 · " + state);
                if (redis) {
                    System.out.println(a.post("/lockState"));
                    System.out.println(b.post("/lockState"));
                }
            } finally {
                if (!first.isDone()) a.post("/resume");
            }
        }
    }

    private static String waitForEvidence(Node node, CompletableFuture<String> response) throws Exception {
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (System.nanoTime() < limit) {
            if (response.isDone()) return "102 응답 완료 · " + response.join();
            String evidence = node.post("/observe");
            if (!evidence.isEmpty()) return evidence;
            Thread.sleep(25);
        }
        throw new TimeoutException("102의 대기 위치 또는 응답 완료를 확인하지 못했습니다.");
    }

    static class Node implements AutoCloseable {
        final String name;
        final Process process;
        final HttpClient client = HttpClient.newHttpClient();
        final CompletableFuture<Integer> port = new CompletableFuture<>();

        Node(String name, String[] args) throws IOException {
            this(name, args.length > 2 ? redislock.RedisSeatServer.class : SeatServer.class,
                    args.length > 2 ? new String[]{name, args[3], args[4]} : new String[]{args[1]});
        }

        Node(String name, Class<?> server, String... arguments) throws IOException {
            this.name = name;
            var builder = new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java").toString(),
                    "-cp", System.getProperty("java.class.path"), server.getName());
            builder.command().addAll(java.util.List.of(arguments));
            builder.environment().put("SEAT_RUN", RUN);
            process = builder.redirectErrorStream(true).start();
            Thread.startVirtualThread(() -> {
                try (var out = process.inputReader()) {
                    for (String line; (line = out.readLine()) != null;) {
                        if (line.startsWith("READY ")) {
                            int number = Integer.parseInt(line.substring(6));
                            System.out.printf("서버 %s · PID %d · 포트 %d%n", name,process.pid(),number);
                            port.complete(number);
                        } else System.out.println("[" + name + "] " + line);
                    }
                } catch (Exception e) {
                    port.completeExceptionally(e);
                } finally {
                    port.completeExceptionally(new IllegalStateException("서버 " + name + " 기동 실패"));
                }
            });
        }

        CompletableFuture<String> send(String path) {
            int number = port.orTimeout(45,TimeUnit.SECONDS).join();
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + number + path))
                    .timeout(Duration.ofSeconds(35)).header("X-Run",RUN)
                    .POST(HttpRequest.BodyPublishers.noBody()).build();
            return client.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
                if (response.statusCode()!=200) throw new IllegalStateException(name + path + " " + response.body());
                return response.body();
            });
        }

        String post(String path) { return send(path).join(); }

        @Override public void close() throws Exception {
            try {
                process.getOutputStream().close();
                if (!process.waitFor(5,TimeUnit.SECONDS)) process.destroyForcibly();
            } finally {
                client.shutdownNow();
            }
        }
    }
}
