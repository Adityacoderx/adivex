package dev.adivex.observability;

import dev.adivex.detection.DetectedFailure;
import dev.adivex.incident.FailureType;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;

/**
 * One committed evidence row is one observation. Several runs may share an
 * incident, and one run may have multiple failure types with overlapping counts.
 */
@Aspect
@Component
@Profile("observability")
public class IncidentDetectionMetrics {

    static final String DETECTIONS = "adivex.incident.detections";
    static final String AFFECTED = "adivex.incident.affected";

    private record Meters(Counter detections, Counter affected) {}

    private final EnumMap<FailureType, Meters> meters = new EnumMap<>(FailureType.class);

    public IncidentDetectionMetrics(MeterRegistry registry) {
        for (FailureType type : List.of(FailureType.DUPLICATE_PAYMENT,
                FailureType.MISSING_PAYMENT, FailureType.PAYMENT_TIMEOUT)) {
            String label = type.name().toLowerCase(Locale.ROOT);
            meters.put(type, new Meters(
                    Counter.builder(DETECTIONS)
                            .description("Committed payment failure observations")
                            .tag("failure_type", label).register(registry),
                    Counter.builder(AFFECTED)
                            .description("Sum of affected counts in committed payment evidence")
                            .tag("failure_type", label).register(registry)));
        }
    }

    // Both save overloads require an enclosing transaction. The internal
    // delegation from one overload to the other does not cross the Spring proxy.
    @AfterReturning(pointcut = "execution(public void dev.adivex.incident.IncidentEvidenceRepository.save(..))"
            + " && args(*,*,*,failure,..)", argNames = "failure")
    public void afterEvidenceSaved(DetectedFailure failure) {
        Meters pair = meters.get(failure.failureType());
        if (pair == null || !TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }

        // A later save in the batch can still fail and roll the entire attempt back.
        int affected = failure.affectedCount();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    pair.detections().increment();
                    pair.affected().increment(affected);
                }
            }
        });
    }
}
