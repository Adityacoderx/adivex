package dev.adivex.repair;

import dev.adivex.detection.PaymentMetrics;
import dev.adivex.incident.IncidentEvidence;
import dev.adivex.incident.IncidentSeverity;
import dev.adivex.repair.RepairVerificationReport.Outcome;
import dev.adivex.tournament.StrategyEvaluation;
import dev.adivex.tournament.TournamentConfig;
import dev.adivex.tournament.TournamentOutcome;
import dev.adivex.tournament.TournamentReport;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static dev.adivex.tournament.TournamentConfig.Scenario.RESPONSE_LOST_AFTER_CHARGE;
import static org.junit.jupiter.api.Assertions.*;

class RepairVerificationEngineTest {

    private final RepairVerificationEngine engine = new RepairVerificationEngine();
    private final TournamentConfig config =
            new TournamentConfig(2000, 15, RESPONSE_LOST_AFTER_CHARGE, 42L);
    private final IncidentEvidence evidence = new IncidentEvidence(
            7L, 4L, UUID.randomUUID(), "RETRY_ONCE", 2000, 2000, 2300, 300, 0,
            300, "Duplicate payment charges detected", IncidentSeverity.CRITICAL,
            Instant.parse("2026-12-25T10:00:00Z"), config);

    private final StrategyEvaluation baseline = new StrategyEvaluation(
            new PaymentMetrics("BASELINE", 2000, 1700, 2000, 0, 0), 2000);
    private final StrategyEvaluation retry = new StrategyEvaluation(
            new PaymentMetrics("RETRY_ONCE", 2000, 2000, 2300, 300, 0), 2000);
    private final StrategyEvaluation passing = new StrategyEvaluation(
            new PaymentMetrics("IDEMPOTENT_RETRY", 2000, 2000, 2000, 0, 0), 2000);
    private final StrategyEvaluation failing = new StrategyEvaluation(
            new PaymentMetrics("IDEMPOTENT_RETRY", 2000, 1999, 2000, 0, 0), 2000);

    private TournamentReport tournament(StrategyEvaluation... runs) {
        return new TournamentReport(config, List.of(runs), TournamentOutcome.VERIFIED_FIX,
                "IDEMPOTENT_RETRY", "Candidate supplied by tournament");
    }

    @Test
    void comparesTheRecordedStrategyRegardlessOfListOrder() {
        var result = engine.verify(evidence, tournament(passing, baseline, retry));
        assertEquals(Outcome.VERIFIED_FIX, result.outcome());
        assertTrue(result.failureReproduced());
        assertEquals(retry.metrics(), result.before());
        assertEquals(result.before(), result.replayed());
        assertEquals(passing.metrics(), result.after());
        assertEquals("IDEMPOTENT_RETRY", result.recommendedStrategy());
    }

    @Test
    void differingAcknowledgementsSuppressEvenAPassingCandidate() {
        var changed = new StrategyEvaluation(
                new PaymentMetrics("RETRY_ONCE", 2000, 1999, 2300, 300, 0), 2000);
        var result = engine.verify(evidence, tournament(baseline, changed, passing));
        assertEquals(Outcome.FAILURE_NOT_REPRODUCED, result.outcome());
        assertFalse(result.failureReproduced());
        assertNull(result.after());
        assertNull(result.recommendedStrategy());
    }

    @Test
    void reproducedFailureWithoutAPassingFixHasNoRecommendation() {
        var report = new TournamentReport(config, List.of(baseline, retry, failing),
                TournamentOutcome.NO_VERIFIED_FIX, null, "No passing strategy");
        var result = engine.verify(evidence, report);
        assertEquals(Outcome.NO_VERIFIED_FIX, result.outcome());
        assertTrue(result.failureReproduced());
        assertNull(result.after());
        assertNull(result.recommendedStrategy());
    }

    @Test
    void rejectsAnotherSeedEvenWhenAggregateMetricsMatch() {
        var changed = new TournamentConfig(2000, 15, RESPONSE_LOST_AFTER_CHARGE, 43L);
        var report = new TournamentReport(changed, List.of(baseline, retry, passing),
                TournamentOutcome.VERIFIED_FIX, "IDEMPOTENT_RETRY", "Other run");
        assertThrows(IllegalArgumentException.class, () -> engine.verify(evidence, report));
    }

    @Test
    void rejectsMissingAndDuplicateSourceStrategies() {
        assertThrows(IllegalArgumentException.class,
                () -> engine.verify(evidence, tournament(baseline, passing)));
        assertThrows(IllegalArgumentException.class,
                () -> engine.verify(evidence, tournament(retry, retry, passing)));
    }

    @Test
    void rejectsAClaimedFixThatFailedOrWasNotEvaluated() {
        assertThrows(IllegalArgumentException.class,
                () -> engine.verify(evidence, tournament(baseline, retry, failing)));
        assertThrows(IllegalArgumentException.class,
                () -> engine.verify(evidence, tournament(baseline, retry)));
    }

    @Test
    void rejectsAnEvaluationWithAnotherOrderTarget() {
        var wrong = new StrategyEvaluation(passing.metrics(), 1000);
        assertThrows(IllegalArgumentException.class,
                () -> engine.verify(evidence, tournament(baseline, retry, wrong)));
    }
}
