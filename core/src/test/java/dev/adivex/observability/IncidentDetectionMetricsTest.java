package dev.adivex.observability;

import dev.adivex.detection.DetectionService;
import dev.adivex.detection.PaymentFailureDetector;
import dev.adivex.detection.PaymentMetrics;
import dev.adivex.incident.IncidentEvidenceRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.EmbeddedDatabaseConnection;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.datasource.password=",
        "management.server.port=0"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY,
        connection = EmbeddedDatabaseConnection.H2)
@ActiveProfiles("observability")
class IncidentDetectionMetricsTest {

    private static final String DETECTIONS = "adivex.incident.detections";
    private static final String AFFECTED = "adivex.incident.affected";
    private static final String DUPLICATE = "duplicate_payment";
    private static final List<String> TYPES =
            List.of(DUPLICATE, "missing_payment", "payment_timeout");
    private static final PaymentMetrics RETRY =
            new PaymentMetrics("RETRY_ONCE", 2000, 2000, 2300, 300, 0);

    @Autowired private MeterRegistry registry;
    @Autowired private DetectionService detection;
    @Autowired private IncidentEvidenceRepository evidence;
    @Autowired private PaymentFailureDetector detector;
    @Autowired private PlatformTransactionManager manager;

    private TransactionTemplate transactions;
    private final Map<String, Double> initial = new HashMap<>();

    @BeforeEach
    void captureCounters() {
        transactions = new TransactionTemplate(manager);
        for (String meter : List.of(DETECTIONS, AFFECTED)) {
            for (String type : TYPES) {
                initial.put(meter + type, value(meter, type));
            }
        }
    }

    private double value(String meter, String type) {
        return registry.get(meter).tag("failure_type", type).counter().count();
    }

    private void assertDelta(String type, int detections, int affected) {
        assertEquals(initial.get(DETECTIONS + type) + detections, value(DETECTIONS, type));
        assertEquals(initial.get(AFFECTED + type) + affected, value(AFFECTED, type));
    }

    @Test
    void onlyThreeFixedSeriesPerMeterEvenAfterMultipleRuns() {
        detection.detectAndCreateIncidents(RETRY);
        detection.detectAndCreateIncidents(RETRY);
        for (String name : List.of(DETECTIONS, AFFECTED)) {
            var counters = registry.find(name).counters();
            assertEquals(3, counters.size());
            for (var counter : counters) {
                var id = counter.getId();
                assertTrue(TYPES.contains(id.getTag("failure_type")));
                assertTrue(id.getTags().stream().allMatch(tag ->
                        Set.of("failure_type", "application").contains(tag.getKey())));
            }
        }
    }

    @Test
    void healthyRunDoesNotMoveAnyCounter() {
        assertTrue(detection.detectAndCreateIncidents(
                new PaymentMetrics("IDEMPOTENT_RETRY", 100, 100, 100, 0, 0)).isEmpty());
        TYPES.forEach(type -> assertDelta(type, 0, 0));
    }

    @Test
    void visibleOnlyAfterOutermostCommit() {
        transactions.executeWithoutResult(status -> {
            detection.detectAndCreateIncidents(RETRY);
            assertDelta(DUPLICATE, 0, 0);
        });
        assertDelta(DUPLICATE, 1, 300);
    }

    @Test
    void rolledBackAttemptCountsNothingAndRetryCountsOnce() {
        transactions.executeWithoutResult(status -> {
            detection.detectAndCreateIncidents(RETRY);
            status.setRollbackOnly();
        });
        assertDelta(DUPLICATE, 0, 0);
        detection.detectAndCreateIncidents(RETRY);
        assertDelta(DUPLICATE, 1, 300);
    }

    @Test
    void oneRunCanContributeToTwoDifferentFailureTypes() {
        detection.detectAndCreateIncidents(
                new PaymentMetrics("BASELINE", 100, 80, 95, 0, 5));
        assertDelta("missing_payment", 1, 5);
        assertDelta("payment_timeout", 1, 20);
        assertDelta(DUPLICATE, 0, 0);
    }

    @Test
    void additionalEvidenceForSameIncidentCountsOnceThroughShortSaveOverload() {
        var incident = detection.detectAndCreateIncidents(RETRY).getFirst();
        var failure = detector.detect(RETRY).getFirst();
        transactions.executeWithoutResult(status -> evidence.save(
                incident.id(), UUID.randomUUID(), RETRY, failure, Instant.now()));
        assertDelta(DUPLICATE, 2, 600);
    }
}
