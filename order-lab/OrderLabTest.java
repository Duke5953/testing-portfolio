import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class OrderLabTest {
    private record Result(String name, boolean passed, String expected, String actual) {}
    private static final List<Result> results = new ArrayList<>();
    private static final HttpClient client = HttpClient.newHttpClient();

    public static void main(String[] args) throws Exception {
        try (OrderLab service = new OrderLab(5)) {
            String base = "http://127.0.0.1:" + service.port();
            check("health endpoint", 200, get(base, "/health").statusCode());
            check("product stock and price", true, get(base, "/products").body().contains("\"stock\":5") && get(base, "/products").body().contains("\"unitPriceCents\":1990"));
            HttpResponse<String> created = post(base, "/orders", "{\"quantity\":2}");
            check("create order status", 201, created.statusCode());
            check("order total is exact integer cents", true, created.body().contains("\"totalCents\":3980"));
            check("successful order deducts stock", true, get(base, "/products").body().contains("\"stock\":3"));
            check("get existing order", 200, get(base, "/orders/1").statusCode());
            HttpResponse<String> insufficient = post(base, "/orders", "{\"quantity\":4}");
            check("insufficient inventory status", 409, insufficient.statusCode());
            check("insufficient inventory has no side effects", true, get(base, "/products").body().contains("\"stock\":3") && get(base, "/orders/2").statusCode() == 404);
            HttpResponse<String> cancelled = post(base, "/orders/1/cancel", "");
            check("cancel order status", 200, cancelled.statusCode());
            check("cancel restores inventory once", true, get(base, "/products").body().contains("\"stock\":5"));
            check("repeated cancel rejected", 409, post(base, "/orders/1/cancel", "").statusCode());
            check("repeated cancel does not over-restore", true, get(base, "/products").body().contains("\"stock\":5"));
            check("missing order returns 404", 404, get(base, "/orders/999").statusCode());
            check("cancel missing order returns 404", 404, post(base, "/orders/999/cancel", "").statusCode());
            check("zero quantity rejected", 400, post(base, "/orders", "{\"quantity\":0}").statusCode());
            check("negative quantity rejected", 400, post(base, "/orders", "{\"quantity\":-1}").statusCode());
            check("decimal quantity rejected", 400, post(base, "/orders", "{\"quantity\":1.5}").statusCode());
            check("empty request rejected", 400, post(base, "/orders", "").statusCode());
            check("malformed JSON rejected", 400, post(base, "/orders", "{oops}").statusCode());
            check("leading zero JSON quantity rejected", 400, post(base, "/orders", "{\"quantity\":01}").statusCode());
            check("extra JSON field rejected", 400, post(base, "/orders", "{\"quantity\":1,\"admin\":true}").statusCode());
            check("unsupported route returns 404", 404, get(base, "/missing").statusCode());
            HttpResponse<String> first = post(base, "/orders", "{\"quantity\":1}");
            HttpResponse<String> second = post(base, "/orders", "{\"quantity\":2}");
            check("consecutive orders succeed", true, first.statusCode() == 201 && second.statusCode() == 201);
            check("consecutive orders maintain cumulative inventory", true, get(base, "/products").body().contains("\"stock\":2"));
        }
        try (OrderLab service = new OrderLab(1)) {
            String base = "http://127.0.0.1:" + service.port();
            var pool = Executors.newFixedThreadPool(8);
            CountDownLatch ready = new CountDownLatch(8), start = new CountDownLatch(1);
            List<Future<Integer>> outcomes = new ArrayList<>();
            for (int i = 0; i < 8; i++) outcomes.add(pool.submit(() -> {
                ready.countDown(); start.await(); return post(base, "/orders", "{\"quantity\":1}").statusCode();
            }));
            ready.await(); start.countDown();
            int accepted = 0, rejected = 0;
            for (Future<Integer> outcome : outcomes) { int status = outcome.get(); if (status == 201) accepted++; if (status == 409) rejected++; }
            pool.shutdown();
            check("concurrent limited-stock requests: one accepted", 1, accepted);
            check("concurrent limited-stock requests: others rejected", 7, rejected);
            check("concurrent requests leave zero stock", true, service.stock() == 0 && get(base, "/products").body().contains("\"stock\":0"));
        }
        writeResults();
        long passed = results.stream().filter(Result::passed).count();
        System.out.println("Results: " + passed + "/" + results.size() + " passed");
        for (Result r : results) System.out.println((r.passed ? "PASS" : "FAIL") + " " + r.name + (r.passed ? "" : " | expected=" + r.expected + " actual=" + r.actual));
        if (passed != results.size()) System.exit(1);
    }

    private static HttpResponse<String> get(String base, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }
    private static HttpResponse<String> post(String base, String path, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build(), HttpResponse.BodyHandlers.ofString());
    }
    private static void check(String name, Object expected, Object actual) {
        boolean pass = expected.equals(actual);
        results.add(new Result(name, pass, String.valueOf(expected), String.valueOf(actual)));
    }
    private static void writeResults() throws Exception {
        Files.createDirectories(Path.of("results"));
        String jdk = System.getProperty("java.version").replace("\\", "\\\\").replace("\"", "\\\"");
        StringBuilder json = new StringBuilder("{\n  \"generatedAt\": \"").append(Instant.now()).append("\",\n  \"javaVersion\": \"").append(jdk)
                .append("\",\n  \"passed\": ").append(results.stream().filter(Result::passed).count()).append(",\n  \"total\": ").append(results.size()).append(",\n  \"cases\": [\n");
        for (int i = 0; i < results.size(); i++) {
            Result r = results.get(i);
            json.append("    {\"name\":\"").append(escape(r.name)).append("\",\"status\":\"").append(r.passed ? "PASS" : "FAIL")
                    .append("\",\"expected\":\"").append(escape(r.expected)).append("\",\"actual\":\"").append(escape(r.actual)).append("\"}")
                    .append(i + 1 == results.size() ? "\n" : ",\n");
        }
        json.append("  ]\n}\n");
        Files.writeString(Path.of("results/results.json"), json, StandardCharsets.UTF_8);
        StringBuilder summary = new StringBuilder("Order Lab test run\nGenerated: ").append(Instant.now()).append("\nJava: ").append(jdk).append("\nPassed: ")
                .append(results.stream().filter(Result::passed).count()).append('/').append(results.size()).append("\n\n");
        for (Result r : results) summary.append(r.passed ? "PASS " : "FAIL ").append(r.name).append(r.passed ? "" : " | expected=" + r.expected + " actual=" + r.actual).append('\n');
        Files.writeString(Path.of("results/summary.txt"), summary, StandardCharsets.UTF_8);
    }
    private static String escape(String value) { return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n"); }
}
