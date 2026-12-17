package dev.adivex.detection;

import dev.adivex.incident.Incident;
import dev.adivex.incident.IncidentService;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DetectionTransactionService {

    private final IncidentService incidentService;

    public DetectionTransactionService(
            IncidentService incidentService) {

        this.incidentService = incidentService;
    }

    @Transactional
    public List<Incident> process(
            List<DetectedFailure> failures) {

        return failures.stream()
                .map(failure ->
                        incidentService.findOrCreateIncident(
                                "payment-demo",
                                failure.failureType(),
                                failure.severity()
                        )
                )
                .toList();
    }
}