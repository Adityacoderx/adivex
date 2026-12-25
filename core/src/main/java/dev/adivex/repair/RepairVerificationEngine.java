package dev.adivex.repair;

import dev.adivex.detection.PaymentMetrics;
import dev.adivex.incident.IncidentEvidence;
import dev.adivex.repair.RepairVerificationReport.Outcome;
import dev.adivex.tournament.StrategyEvaluation;
import dev.adivex.tournament.TournamentOutcome;
import dev.adivex.tournament.TournamentReport;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
public class RepairVerificationEngine {

    public RepairVerificationReport verify(IncidentEvidence evidence, TournamentReport tournament) {
        var config = evidence.simulationConfig();
        if (config == null || !config.equals(tournament.config())) {
            throw new IllegalArgumentException("Tournament configuration does not match the evidence");
        }

        var before = new PaymentMetrics(evidence.strategy(), evidence.orders(),
                evidence.acknowledged(), evidence.charges(), evidence.duplicates(), evidence.missing());

        Map<String, StrategyEvaluation> runs = new HashMap<>();
        for (var run : tournament.evaluations()) {
            if (run.expectedOrders() != config.orders()) {
                throw new IllegalArgumentException("Inconsistent tournament order target");
            }
            if (runs.putIfAbsent(run.metrics().strategy(), run) != null) {
                throw new IllegalArgumentException("Duplicate tournament strategy");
            }
        }

        // Compare the original strategy, even when the incident came from a retry.
        var original = runs.get(before.strategy());
        if (original == null) {
            throw new IllegalArgumentException("Original strategy missing from tournament");
        }
        var replayed = original.metrics();
        if (!before.equals(replayed) || original.passed()) {
            return new RepairVerificationReport(evidence.incidentId(), evidence.runId(),
                    evidence.id(), config, before, replayed, null, Outcome.FAILURE_NOT_REPRODUCED,
                    "The original strategy did not reproduce the recorded failure metrics.");
        }

        if (tournament.outcome() == TournamentOutcome.VERIFIED_FIX) {
            var candidate = runs.get(tournament.recommendedStrategy());
            if (candidate == null || !candidate.passed()) {
                throw new IllegalArgumentException("Recommended strategy is absent or failed its checks");
            }
            return new RepairVerificationReport(evidence.incidentId(), evidence.runId(),
                    evidence.id(), config, before, replayed, candidate.metrics(), Outcome.VERIFIED_FIX,
                    "The original failure metrics matched and the repair passed all simulation checks.");
        }

        return new RepairVerificationReport(evidence.incidentId(), evidence.runId(),
                evidence.id(), config, before, replayed, null, Outcome.NO_VERIFIED_FIX,
                "The failure metrics matched, but the tournament did not verify a repair.");
    }
}
