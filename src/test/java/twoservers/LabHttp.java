package twoservers;

import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

public final class LabHttp {
    public interface Handler {
        String post(String path) throws Exception;
    }

    public static void serve(Handler handler, Runnable onStop) throws Exception {
        try (var workers = Executors.newFixedThreadPool(5)) {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(workers);
            server.createContext("/", exchange -> {
                try (exchange) {
                    if (!"POST".equals(exchange.getRequestMethod()) ||
                            !System.getenv("SEAT_RUN").equals(exchange.getRequestHeaders().getFirst("X-Run"))) {
                        exchange.sendResponseHeaders(403, -1);
                        return;
                    }
                    String body;
                    int code = 200;
                    try {
                        body = handler.post(exchange.getRequestURI().getPath());
                    } catch (Exception e) {
                        code = 500;
                        body = e.toString();
                        e.printStackTrace();
                    }
                    byte[] response = body.getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(code, response.length);
                    exchange.getResponseBody().write(response);
                }
            });
            server.start();
            System.out.println("READY " + server.getAddress().getPort());
            try {
                System.in.read(); // 실행기가 종료되면 파이프가 닫힌다.
            } finally {
                onStop.run();
                server.stop(0);
            }
        }
    }
}
