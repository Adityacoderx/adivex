package dev.adivex.incident;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.adivex.tournament.TournamentConfig;

import java.time.Instant;
import java.util.UUID;

public record IncidentEvidence(
        Long id,
        Long incidentId,
        UUID runId,
        String strategy,
        int orders,
        int acknowledged,
        int charges,
        int duplicates,
        int missing,
        int affectedCount,
        String reason,
        IncidentSeverity detectedSeverity,
        Instant recordedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        TournamentConfig simulationConfig
) {
    public IncidentEvidence {
        if (simulationConfig != null && simulationConfig.orders() != orders) {
            throw new IllegalArgumentException(
                    "Simulation order count must match evidence orders");
        }
    }

    // Existing callers can still create evidence without a simulation.
    public IncidentEvidence(
            Long id,
            Long incidentId,
            UUID runId,
            String strategy,
            int orders,
            int acknowledged,
            int charges,
            int duplicates,
            int missing,
            int affectedCount,
            String reason,
            IncidentSeverity detectedSeverity,
            Instant recordedAt) {

        this(id, incidentId, runId, strategy, orders, acknowledged, charges,
                duplicates, missing, affectedCount, reason, detectedSeverity,
                recordedAt, null);
    }

    @JsonProperty("expectedCharges")
    public int expectedCharges() {
        return orders;
    }
}
