package dev.adivex.detection;

import dev.adivex.incident.Incident;
import dev.adivex.incident.IncidentConstraints;
import dev.adivex.tournament.TournamentConfig;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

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
        return detectAndCreateIncidents(replayClient.fetchMetrics(strategy));
    }

    public List<Incident> detectAndCreateIncidents(PaymentMetrics metrics) {
        // Manual metrics and the original replay endpoint have no recorded seed.
        return detectAndCreateIncidents(metrics, UUID.randomUUID(), null);
    }

    public SimulationDetectionResult detectFromSimulation(
            String strategy,
            TournamentConfig config) {

        // Fetch once, before opening the database transaction.
        PaymentMetrics metrics = replayClient.fetchSimulation(strategy, config);
        UUID runId = UUID.randomUUID();
        List<Incident> incidents = detectAndCreateIncidents(metrics, runId, config);

        return new SimulationDetectionResult(runId, config, metrics, incidents);
    }

    private List<Incident> detectAndCreateIncidents(
            PaymentMetrics metrics,
            UUID runId,
            TournamentConfig simulationConfig) {

        List<DetectedFailure> failures = detector.detect(metrics);

        if (failures.isEmpty()) {
            return List.of();
        }

        Instant recordedAt = Instant.now();

        try {
            return transactionService.process(
                    failures, metrics, runId, recordedAt, simulationConfig);
        } catch (DataIntegrityViolationException exception) {
            if (!IncidentConstraints.isDuplicateActiveIncident(exception)) {
                throw exception;
            }

            // Only retry the database work, with the same observation and run ID.
            return transactionService.process(
                    failures, metrics, runId, recordedAt, simulationConfig);
        }
    }
}
