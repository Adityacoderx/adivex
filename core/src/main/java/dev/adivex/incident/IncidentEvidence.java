package dev.adivex.incident;

import com.fasterxml.jackson.annotation.JsonProperty;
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
        Instant recordedAt
) {
    @JsonProperty("expectedCharges")
    public int expectedCharges() {
        return orders;
    }
}