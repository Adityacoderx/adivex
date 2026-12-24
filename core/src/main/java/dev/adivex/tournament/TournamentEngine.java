package dev.adivex.tournament;

import dev.adivex.detection.PaymentMetrics;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class TournamentEngine {

    public static final List<String> STRATEGIES = List.of(
            "BASELINE",
            "RETRY_ONCE",
            "IDEMPOTENT_RETRY"
    );

    public TournamentReport evaluate(
            TournamentConfig config,
            List<PaymentMetrics> runs) {

        if (runs == null || runs.size() != STRATEGIES.size()) {
            throw new IllegalStateException(
                    "Incomplete tournament results");
        }

        Map<String, StrategyEvaluation> results = new HashMap<>();

        for (PaymentMetrics run : runs) {

            if (run == null
                    || !STRATEGIES.contains(run.strategy())
                    || run.orders() != config.orders()) {

                throw new IllegalStateException(
                        "Invalid simulation result");
            }

            StrategyEvaluation evaluation =
                    new StrategyEvaluation(run, config.orders());

            if (results.putIfAbsent(
                    run.strategy(), evaluation) != null) {

                throw new IllegalStateException(
                        "Duplicate strategy result");
            }
        }

        List<StrategyEvaluation> evaluations = STRATEGIES.stream()
                .map(results::get)
                .toList();

        StrategyEvaluation baseline = results.get("BASELINE");

        StrategyEvaluation retry = results.get("RETRY_ONCE");

        StrategyEvaluation idempotent =
                results.get("IDEMPOTENT_RETRY");

        if (baseline.passed()) {

            return new TournamentReport(
                    config,
                    evaluations,
                    TournamentOutcome.NO_REPAIR_NEEDED,
                    null,
                    "Baseline passed all verification checks."
            );
        }

        if (idempotent.passed()) {

            return new TournamentReport(
                    config,
                    evaluations,
                    TournamentOutcome.VERIFIED_FIX,
                    "IDEMPOTENT_RETRY",
                    "Idempotent retry passed all verification checks "
                            + "and is preferred for duplicate protection."
            );
        }

        if (retry.passed()) {

            return new TournamentReport(
                    config,
                    evaluations,
                    TournamentOutcome.VERIFIED_FIX,
                    "RETRY_ONCE",
                    "Retry once passed all verification checks "
                            + "for this simulated workload."
            );
        }

        return new TournamentReport(
                config,
                evaluations,
                TournamentOutcome.NO_VERIFIED_FIX,
                null,
                "No repair strategy passed all verification checks."
        );
    }
}