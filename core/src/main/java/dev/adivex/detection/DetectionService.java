package dev.adivex.detection;

import dev.adivex.incident.Incident;

import java.util.List;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class DetectionService {

    private final PaymentFailureDetector detector;
    private final DetectionTransactionService transactionService;
    private final PaymentReplayClient replayClient;

public DetectionService(
        PaymentFailureDetector detector,
        DetectionTransactionService transactionService,
        PaymentReplayClient replayClient) {

    this.detector = detector;
    this.transactionService = transactionService;
    this.replayClient = replayClient;
}
public List<Incident> detectFromReplay(String strategy) {

    PaymentMetrics metrics = replayClient.fetchMetrics(strategy);

    return detectAndCreateIncidents(metrics);
}

    public List<Incident> detectAndCreateIncidents(
            PaymentMetrics metrics) {

        List<DetectedFailure> failures =
                detector.detect(metrics);

        if (failures.isEmpty()) {
            return List.of();
        }

        try {
            return transactionService.process(failures);

        } catch (DataIntegrityViolationException exception) {

            if (!isDuplicateIncident(exception)) {
                throw exception;
            }

            return transactionService.process(failures);
        }
    }

    private boolean isDuplicateIncident(Throwable exception) {

        Throwable cause = exception;

        while (cause != null) {

            if (cause instanceof ConstraintViolationException violation
                    && "23505".equals(violation.getSQLState())
                    && "uq_active_incident".equals(
                            violation.getConstraintName())) {

                return true;
            }

            cause = cause.getCause();
        }

        return false;
    }
}