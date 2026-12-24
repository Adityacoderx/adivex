package dev.adivex.tournament;

import java.util.List;
import java.util.Objects;

public record TournamentReport(

        TournamentConfig config,
        List<StrategyEvaluation> evaluations,
        TournamentOutcome outcome,
        String recommendedStrategy,
        String reason

) {

    public TournamentReport {

        Objects.requireNonNull(config, "Config is required");
        Objects.requireNonNull(outcome, "Outcome is required");

        evaluations = List.copyOf(evaluations);

        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException(
                    "Reason is required");
        }

        if (outcome == TournamentOutcome.VERIFIED_FIX) {

            if (recommendedStrategy == null
                    || recommendedStrategy.isBlank()) {

                throw new IllegalArgumentException(
                        "Verified fix requires a strategy");
            }

        } else if (recommendedStrategy != null) {

            throw new IllegalArgumentException(
                    "Only a verified fix can recommend a strategy");
        }
    }
}