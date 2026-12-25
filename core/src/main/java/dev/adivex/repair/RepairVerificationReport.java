package dev.adivex.repair;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.adivex.detection.PaymentMetrics;
import dev.adivex.tournament.TournamentConfig;

import java.util.UUID;

/** Results of a simulation. Verification alone never changes the incident status. */
public record RepairVerificationReport(
        Long incidentId,
        UUID runId,
        Long evidenceId,
        TournamentConfig simulationConfig,
        PaymentMetrics before,
        PaymentMetrics replayed,
        PaymentMetrics after,
        Outcome outcome,
        String reason
) {
    public enum Outcome {
        FAILURE_NOT_REPRODUCED,
        NO_VERIFIED_FIX,
        VERIFIED_FIX
    }

    public RepairVerificationReport {
        if ((outcome == Outcome.VERIFIED_FIX) != (after != null)) {
            throw new IllegalArgumentException(
                    "Only a verified repair can include after metrics");
        }
    }

    @JsonProperty(value = "recommendedStrategy", access = JsonProperty.Access.READ_ONLY)
    public String recommendedStrategy() {
        return after == null ? null : after.strategy();
    }

    @JsonProperty(value = "failureReproduced", access = JsonProperty.Access.READ_ONLY)
    public boolean failureReproduced() {
        return outcome != Outcome.FAILURE_NOT_REPRODUCED;
    }
}
