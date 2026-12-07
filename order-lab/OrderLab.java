import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class OrderLab implements AutoCloseable {
    static final int UNIT_PRICE_CENTS = 1990;
    private final HttpServer server;
    private final Map<Integer, Order> orders = new LinkedHashMap<>();
    private final AtomicInteger nextId = new AtomicInteger(1);
    private int stock;

    OrderLab(int initialStock) throws IOException {
        if (initialStock < 0) throw new IllegalArgumentException("stock must be non-negative");
        stock = initialStock;
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread thread = new Thread(r, "order-lab-http");
            thread.setDaemon(true);
            return thread;
        }));
        server.start();
    }

    int port() { return server.getAddress().getPort(); }
    synchronized int stock() { return stock; }
    @Override public void close() { server.stop(0); }

    private void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        try {
            if (method.equals("GET") && path.equals("/health")) { send(exchange, 200, "{\"status\":\"ok\"}"); return; }
            if (method.equals("GET") && path.equals("/products")) {
                send(exchange, 200, "{\"productId\":\"sample-1\",\"unitPriceCents\":" + UNIT_PRICE_CENTS + ",\"stock\":" + stock() + "}"); return;
            }
            if (method.equals("POST") && path.equals("/orders")) { createOrder(exchange); return; }
            Matcher matcher = Pattern.compile("^/orders/([0-9]+)(/cancel)?$").matcher(path);
            if (matcher.matches()) {
                int id;
                try { id = Integer.parseInt(matcher.group(1)); }
                catch (NumberFormatException e) { send(exchange, 404, error("order_not_found")); return; }
                if (method.equals("GET") && matcher.group(2) == null) { getOrder(exchange, id); return; }
                if (method.equals("POST") && matcher.group(2) != null) { cancelOrder(exchange, id); return; }
            }
            send(exchange, 404, error("not_found"));
        } catch (IOException e) {
            throw e;
        } catch (RuntimeException e) {
            send(exchange, 400, error("invalid_request"));
        } finally {
            exchange.close();
        }
    }

    private void createOrder(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Matcher matcher = Pattern.compile("\\s*\\{\\s*\"quantity\"\\s*:\\s*(0|[1-9][0-9]*)\\s*}\\s*").matcher(body);
        if (!matcher.matches()) { send(exchange, 400, error("invalid_quantity")); return; }
        int quantity;
        try { quantity = Integer.parseInt(matcher.group(1)); }
        catch (NumberFormatException e) { send(exchange, 400, error("invalid_quantity")); return; }
        if (quantity < 1) { send(exchange, 400, error("invalid_quantity")); return; }
        synchronized (this) {
            if (quantity > stock) { send(exchange, 409, error("insufficient_stock")); return; }
            stock -= quantity;
            int id = nextId.getAndIncrement();
            Order order = new Order(id, quantity, quantity * (long) UNIT_PRICE_CENTS, "created");
            orders.put(id, order);
            send(exchange, 201, order.json());
        }
    }

    private synchronized void getOrder(HttpExchange exchange, int id) throws IOException {
        Order order = orders.get(id);
        send(exchange, order == null ? 404 : 200, order == null ? error("order_not_found") : order.json());
    }

    private synchronized void cancelOrder(HttpExchange exchange, int id) throws IOException {
        Order order = orders.get(id);
        if (order == null) { send(exchange, 404, error("order_not_found")); return; }
        if (order.status.equals("cancelled")) { send(exchange, 409, error("order_already_cancelled")); return; }
        order.status = "cancelled";
        stock += order.quantity;
        send(exchange, 200, order.json());
    }

    private static String error(String code) { return "{\"error\":\"" + code + "\"}"; }
    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static final class Order {
        final int id, quantity;
        final long totalCents;
        String status;
        Order(int id, int quantity, long totalCents, String status) {
            this.id = id; this.quantity = quantity; this.totalCents = totalCents; this.status = status;
        }
        String json() {
            return "{\"id\":" + id + ",\"quantity\":" + quantity + ",\"totalCents\":" + totalCents + ",\"status\":\"" + status + "\"}";
        }
    }
}
