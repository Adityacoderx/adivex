package dev.adivex.detection;

import dev.adivex.incident.Incident;
import dev.adivex.incident.IncidentService;
import dev.adivex.incident.IncidentEvidenceRepository;
import dev.adivex.tournament.TournamentConfig;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DetectionTransactionService {

    private final IncidentService incidentService;
    private final IncidentEvidenceRepository evidenceRepository;

    public DetectionTransactionService(
            IncidentService incidentService,
            IncidentEvidenceRepository evidenceRepository) {

        this.incidentService = incidentService;
        this.evidenceRepository = evidenceRepository;
    }

    @Transactional
    public List<Incident> process(
            List<DetectedFailure> failures,
            PaymentMetrics metrics,
            UUID runId,
            Instant recordedAt) {

        return process(
                failures,
                metrics,
                runId,
                recordedAt,
                null);
    }

    @Transactional
    public List<Incident> process(
            List<DetectedFailure> failures,
            PaymentMetrics metrics,
            UUID runId,
            Instant recordedAt,
            TournamentConfig simulationConfig) {

        List<Incident> incidents = new ArrayList<>();

        for (DetectedFailure failure : failures) {

            Incident incident =
                    incidentService.findOrCreateIncident(
                            "payment-demo",
                            failure.failureType(),
                            failure.severity());

            evidenceRepository.save(
                    incident.id(),
                    runId,
                    metrics,
                    failure,
                    recordedAt,
                    simulationConfig);

            incidents.add(incident);
        }

        return List.copyOf(incidents);
    }
}