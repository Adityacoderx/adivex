package dev.adivex.detection;

import dev.adivex.incident.FailureType;
import dev.adivex.incident.IncidentSeverity;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

@Component
public class PaymentFailureDetector {

    public List<DetectedFailure> detect(PaymentMetrics metrics) {

        List<DetectedFailure> failures = new ArrayList<>();

        if (metrics.duplicates() > 0) {

            failures.add(new DetectedFailure(
                    FailureType.DUPLICATE_PAYMENT,
                    IncidentSeverity.CRITICAL,
                    "Duplicate payment charges detected",
                    metrics.duplicates()
            ));
        }

        if (metrics.missing() > 0) {

            failures.add(new DetectedFailure(
                    FailureType.MISSING_PAYMENT,
                    IncidentSeverity.CRITICAL,
                    "Missing payments detected",
                    metrics.missing()
            ));
        }

        if (metrics.acknowledged() < metrics.orders()) {

            int unacknowledged =
                    metrics.orders() - metrics.acknowledged();

            failures.add(new DetectedFailure(
                    FailureType.PAYMENT_TIMEOUT,
                    IncidentSeverity.HIGH,
                    "Payment acknowledgements missing",
                    unacknowledged
            ));
        }

        return List.copyOf(failures);
    }
}