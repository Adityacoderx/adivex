package dev.adivex.detection;

import dev.adivex.incident.Incident;
import dev.adivex.tournament.TournamentConfig;

import java.util.List;
import java.util.UUID;

/** One simulation run can produce several incidents, or none. */
public record SimulationDetectionResult(
        UUID runId,
        TournamentConfig simulationConfig,
        PaymentMetrics metrics,
        List<Incident> incidents
) {
    public SimulationDetectionResult {
        incidents = List.copyOf(incidents);
    }
}
