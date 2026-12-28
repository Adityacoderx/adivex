package dev.adivex.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;

class PaymentRequestMetricsFilterTest {
    private static final String URL = "/api/payments";
    private static final String NAME = "adivex.payment.requests";
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final PaymentRequestMetricsFilter filter = new PaymentRequestMetricsFilter(meters);

    @AfterEach
    void closeRegistry() {
        meters.close();
    }

    @Test
    void oneCreationAndNinetyNineRetriesAreNotOneHundredCreations() throws Exception {
        send(201, "false");
        for (int i = 0; i < 99; i++) {
            send(200, "true");
        }
        assertEquals(1.0, count("created"));
        assertEquals(99.0, count("replayed"));
        assertEquals(100.0, total());
    }

    @Test
    void separatesConflictsRejectionsAndServerFailures() throws Exception {
        send(409, null);
        send(400, null);
        send(413, null);
        send(415, null);
        send(503, null);
        assertEquals(1.0, count("conflict"));
        assertEquals(3.0, count("rejected"));
        assertEquals(1.0, count("error"));
        assertEquals(5.0, total());
    }

    @Test
    void unhandledExceptionIsPropagatedAndCountedOnlyOnce() {
        var failure = new ServletException("service failed");
        var actual = assertThrows(ServletException.class, () ->
                filter.doFilter(new MockHttpServletRequest("POST", URL),
                        new MockHttpServletResponse(), (request, response) -> {
                            throw failure;
                        }));
        assertSame(failure, actual);
        assertEquals(1.0, count("error"));
        assertEquals(1.0, total());
    }

    @Test
    void missingOrContradictoryReplayHeadersNeverClaimSuccess() throws Exception {
        send(200, null);
        send(201, "true");
        send(200, "false");
        send(302, null);
        assertEquals(4.0, count("other"));
        assertEquals(4.0, total());
    }

    @Test
    void ignoresUnrelatedRoutesAndMethodsButAcceptsAContextPath() throws Exception {
        for (var request : new MockHttpServletRequest[]{
                new MockHttpServletRequest("GET", URL),
                new MockHttpServletRequest("POST", URL + "/other"),
                new MockHttpServletRequest("POST", "/api/detection/payments"),
                new MockHttpServletRequest("GET", "/actuator/prometheus")}) {
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (req, res) -> response.setStatus(409));
            assertEquals(409, response.getStatus());
        }
        assertEquals(0.0, total());
        var scoped = new MockHttpServletRequest("POST", "/app" + URL);
        scoped.setContextPath("/app");
        var response = new MockHttpServletResponse();
        filter.doFilter(scoped, response, (req, res) -> response.setStatus(409));
        assertEquals(1.0, count("conflict"));
        assertEquals(1.0, total());
    }

    @Test
    void varyingKeysAndBodiesCannotCreateExtraTimeSeries() throws Exception {
        assertEquals(6, meters.getMeters().size());
        assertEquals(0.0, total());
        for (int i = 0; i < 100; i++) {
            var request = new MockHttpServletRequest("POST", URL);
            request.addHeader("Idempotency-Key", "private-" + i);
            request.setContent(("{\"orderId\":\"test-" + i + "\"}").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (req, res) -> response.setStatus(400));
        }
        assertEquals(6, meters.getMeters().size());
        assertEquals(100.0, count("rejected"));
        meters.getMeters().forEach(meter -> {
            assertEquals(NAME, meter.getId().getName());
            assertEquals(1, meter.getId().getTags().size());
            assertNotNull(meter.getId().getTag("result"));
        });
    }

    private void send(int status, String replay) throws Exception {
        var response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("POST", URL), response, (req, res) -> {
            response.setStatus(status);
            if (replay != null) response.setHeader("Idempotency-Replayed", replay);
        });
        assertEquals(status, response.getStatus());
        assertEquals(replay, response.getHeader("Idempotency-Replayed"));
    }

    private double count(String result) {
        return meters.get(NAME).tag("result", result).counter().count();
    }

    private double total() {
        return meters.get(NAME).counters().stream().mapToDouble(Counter::count).sum();
    }
}
