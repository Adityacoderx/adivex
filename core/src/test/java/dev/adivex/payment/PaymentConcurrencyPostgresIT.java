package dev.adivex.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.adivex.CoreApp;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

// Explicit PostgreSQL integration test. Each run leaves one synthetic charge in
// the test database. Never send these requests to an already running server.
class PaymentConcurrencyPostgresIT {

    private static final int REQUESTS = 100;
    private static final String DB = "adivex_migration_test";
    private static final long AMOUNT = 100_000L;
    private final String key = "it-" + UUID.randomUUID();
    private final String order = "TEST-" + UUID.randomUUID();

    @Test
    void oneChargeSurvivesConcurrentRetriesAndApplicationRestart() throws Exception {
        PaymentReceipt original;
        try (var app = startCore(); var http = client()) {
            var db = checkedDatabase(app);
            assertTrue(rows(db).isEmpty(), "This test requires a fresh key and order");
            var json = app.getBean(ObjectMapper.class);
            var replies = burst(http, request(app, order, AMOUNT));
            int created = 0;
            int replayed = 0;
            var receipts = new ArrayList<PaymentReceipt>();
            for (var reply : replies) {
                switch (reply.statusCode()) {
                    case 201 -> created++;
                    case 200 -> replayed++;
                    default -> fail("Unexpected payment response HTTP " + reply.statusCode());
                }
                receipts.add(receipt(json, reply));
            }
            assertEquals(1, created, "Exactly one POST should create the charge");
            assertEquals(REQUESTS - 1, replayed);
            original = receipts.getFirst();
            assertTrue(original.paymentId() > 0);
            assertNotNull(original.createdAt());
            assertEquals(order, original.orderId());
            assertEquals(AMOUNT, original.amountPaise());
            for (var item : receipts) {
                assertEquals(original, item, "All callers must receive the original receipt");
            }
            assertEquals(List.of(original), rows(db), "Check the committed PostgreSQL rows");
            System.out.printf("ADIVEX burst | HTTP 201=%d | HTTP 200=%d | rows=1 | paymentId=%d%n",
                    created, replayed, original.paymentId());

            assertEquals(409, http.send(request(app, order, AMOUNT + 1),
                    HttpResponse.BodyHandlers.discarding()).statusCode());
            assertEquals(409, http.send(request(app, order + "-changed", AMOUNT),
                    HttpResponse.BodyHandlers.discarding()).statusCode());
            assertEquals(List.of(original), rows(db));
            System.out.println("ADIVEX conflicts | changed amount=409 | changed order=409 | row unchanged");
        }

        // Both the web server and the JPA connection pool have been closed.
        // A new Spring context starts in the same JVM against the same database.
        try (var app = startCore(); var http = client()) {
            var db = checkedDatabase(app);
            assertEquals(List.of(original), rows(db), "Original charge missing before retry");
            var reply = http.send(request(app, order, AMOUNT), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, reply.statusCode());
            assertEquals(original, receipt(app.getBean(ObjectMapper.class), reply));
            assertEquals(List.of(original), rows(db));
            System.out.printf("ADIVEX restart | HTTP 200 | same receipt | rows=1 | paymentId=%d%n",
                    original.paymentId());
        }
    }

    private static ServletWebServerApplicationContext startCore() {
        String password = System.getenv("ADIVEX_DB_PASSWORD");
        assertTrue(password != null && !password.isBlank(), "Set ADIVEX_DB_PASSWORD first");
        return (ServletWebServerApplicationContext) SpringApplication.run(CoreApp.class,
                "--server.address=127.0.0.1", "--server.port=0",
                "--spring.datasource.url=jdbc:postgresql://127.0.0.1:5432/" + DB,
                "--spring.datasource.username=adivex_user",
                "--spring.datasource.password=${ADIVEX_DB_PASSWORD}",
                "--spring.flyway.enabled=false",
                "--spring.sql.init.mode=never",
                "--spring.jpa.hibernate.ddl-auto=validate",
                "--spring.main.banner-mode=off");
    }

    private static JdbcTemplate checkedDatabase(ServletWebServerApplicationContext app) {
        var db = app.getBean(JdbcTemplate.class);
        assertEquals(DB, db.queryForObject("SELECT current_database()", String.class));
        assertEquals(Boolean.TRUE, db.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM public.flyway_schema_history
                               WHERE version = '5' AND success)
                """, Boolean.class), "V5 must already be installed on the test database");
        return db;
    }

    private List<PaymentReceipt> rows(JdbcTemplate db) {
        // Look up both identifiers to catch any extra row written with a different key.
        return db.query("""
                SELECT id, order_id, amount_paise, created_at, idempotency_key
                FROM public.payment_ledger WHERE idempotency_key = ? OR order_id = ?
                """, (rs, index) -> {
            assertEquals(key, rs.getString("idempotency_key"));
            return new PaymentReceipt(rs.getLong("id"), rs.getString("order_id"),
                    rs.getLong("amount_paise"), rs.getTimestamp("created_at").toInstant());
        }, key, order);
    }

    private static HttpClient client() {
        return HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .proxy(HttpClient.Builder.NO_PROXY)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    private HttpRequest request(ServletWebServerApplicationContext app, String orderId, long amount) {
        int port = app.getWebServer().getPort();
        String body = """
                {"orderId":"%s","amountPaise":%s}
                """.formatted(orderId, Long.toString(amount));
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/payments"))
                .timeout(Duration.ofSeconds(45))
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", key)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    private static PaymentReceipt receipt(ObjectMapper json, HttpResponse<String> response)
            throws Exception {
        assertEquals(Boolean.toString(response.statusCode() == 200),
                response.headers().firstValue("Idempotency-Replayed").orElseThrow());
        return json.readValue(response.body(), PaymentReceipt.class);
    }

    private static List<HttpResponse<String>> burst(HttpClient http, HttpRequest request)
            throws Exception {
        var ready = new CountDownLatch(REQUESTS);
        var start = new CountDownLatch(1);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var jobs = new ArrayList<Future<HttpResponse<String>>>();
            try {
                for (int i = 0; i < REQUESTS; i++) {
                    jobs.add(workers.submit(() -> {
                        ready.countDown();
                        if (!start.await(30, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("Request start timed out");
                        }
                        return http.send(request, HttpResponse.BodyHandlers.ofString());
                    }));
                }
                assertTrue(ready.await(15, TimeUnit.SECONDS), "Workers did not become ready");
            } finally {
                start.countDown();
            }
            var results = new ArrayList<HttpResponse<String>>();
            for (var job : jobs) {
                results.add(job.get(60, TimeUnit.SECONDS));
            }
            return results;
        }
    }
}
