package dev.adivex.detection;

import dev.adivex.incident.FailureType;
import dev.adivex.incident.IncidentSeverity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PaymentFailureDetectorTest {

    private final PaymentFailureDetector detector = new PaymentFailureDetector();

    @Test
    void shouldNotDetectFailureForHealthyPayments() {

        PaymentMetrics metrics = new PaymentMetrics(
                "IDEMPOTENT_RETRY",
                100,
                100,
                100,
                0,
                0);

        var failures = detector.detect(metrics);

        assertTrue(failures.isEmpty());
    }

    @Test
    void shouldDetectDuplicatePayments() {

        PaymentMetrics metrics = new PaymentMetrics(
                "RETRY_ONCE",
                100,
                100,
                120,
                20,
                0);

        var failures = detector.detect(metrics);

        assertEquals(1, failures.size());

        DetectedFailure failure = failures.getFirst();

        assertEquals(FailureType.DUPLICATE_PAYMENT,
                failure.failureType());

        assertEquals(IncidentSeverity.CRITICAL,
                failure.severity());

        assertEquals(20, failure.affectedCount());
    }

    @Test
    void shouldDetectMissingPayments() {

        PaymentMetrics metrics = new PaymentMetrics(
                "MISSING_PAYMENT_TEST",
                100,
                100,
                95,
                0,
                5);

        var failures = detector.detect(metrics);

        assertEquals(1, failures.size());

        DetectedFailure failure = failures.getFirst();

        assertEquals(FailureType.MISSING_PAYMENT,
                failure.failureType());

        assertEquals(IncidentSeverity.CRITICAL,
                failure.severity());

        assertEquals(5, failure.affectedCount());
    }
    @Test
void shouldDetectPaymentTimeout() {

    PaymentMetrics metrics = new PaymentMetrics(
            "BASELINE",
            100,
            80,
            100,
            0,
            0
    );

    var failures = detector.detect(metrics);

    assertEquals(1, failures.size());

    DetectedFailure failure = failures.getFirst();

    assertEquals(FailureType.PAYMENT_TIMEOUT,
            failure.failureType());

    assertEquals(IncidentSeverity.HIGH,
            failure.severity());

    assertEquals(20, failure.affectedCount());
}
@Test
void shouldDetectMultipleFailures() {

    PaymentMetrics metrics = new PaymentMetrics(
            "MULTIPLE_FAILURES",
            100,
            80,
            115,
            20,
            5
    );

    var failures = detector.detect(metrics);

    assertEquals(3, failures.size());

    assertTrue(failures.stream().anyMatch(f ->
            f.failureType() == FailureType.DUPLICATE_PAYMENT
            && f.affectedCount() == 20));

    assertTrue(failures.stream().anyMatch(f ->
            f.failureType() == FailureType.MISSING_PAYMENT
            && f.affectedCount() == 5));

    assertTrue(failures.stream().anyMatch(f ->
            f.failureType() == FailureType.PAYMENT_TIMEOUT
            && f.affectedCount() == 20));
}
@Test
void shouldRejectInconsistentPaymentMetrics() {

    IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> new PaymentMetrics(
                    "INVALID_TEST",
                    100,
                    100,
                    150,
                    20,
                    0
            )
    );

    assertEquals("Inconsistent payment metrics",
            exception.getMessage());
}
}