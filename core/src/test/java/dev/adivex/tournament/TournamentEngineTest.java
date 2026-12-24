package dev.adivex.tournament;

import dev.adivex.detection.PaymentMetrics;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TournamentEngineTest {

    private final TournamentEngine engine =
            new TournamentEngine();

    private final TournamentConfig config =
            new TournamentConfig(
                    2000,
                    15,
                    TournamentConfig.Scenario.RESPONSE_LOST_AFTER_CHARGE,
                    42L);

    private PaymentMetrics success(String strategy) {

        return new PaymentMetrics(
                strategy, 2000, 2000, 2000, 0, 0);
    }

    private PaymentMetrics failed(String strategy) {

        return new PaymentMetrics(
                strategy, 2000, 1700, 2000, 0, 0);
    }

    @Test
    void shouldRecommendIdempotentRetry() {

        var report = engine.evaluate(config, List.of(
                failed("BASELINE"),
                new PaymentMetrics(
                        "RETRY_ONCE", 2000, 2000, 2300, 300, 0),
                success("IDEMPOTENT_RETRY")
        ));

        assertEquals(TournamentOutcome.VERIFIED_FIX,
                report.outcome());

        assertEquals("IDEMPOTENT_RETRY",
                report.recommendedStrategy());

        assertEquals(3, report.evaluations().size());
    }

    @Test
    void shouldReturnNoRepairNeeded() {

        var healthyConfig = new TournamentConfig(
                2000, 0, TournamentConfig.Scenario.NONE, 42L);

        var report = engine.evaluate(healthyConfig, List.of(
                success("BASELINE"),
                success("RETRY_ONCE"),
                success("IDEMPOTENT_RETRY")
        ));

        assertEquals(TournamentOutcome.NO_REPAIR_NEEDED,
                report.outcome());

        assertNull(report.recommendedStrategy());
    }

    @Test
    void shouldReturnNoVerifiedFix() {

        var report = engine.evaluate(config, List.of(
                failed("BASELINE"),
                failed("RETRY_ONCE"),
                failed("IDEMPOTENT_RETRY")
        ));

        assertEquals(TournamentOutcome.NO_VERIFIED_FIX,
                report.outcome());

        assertNull(report.recommendedStrategy());
    }

    @Test
    void shouldPreferIdempotentWhenBothPass() {

        var report = engine.evaluate(config, List.of(
                failed("BASELINE"),
                success("RETRY_ONCE"),
                success("IDEMPOTENT_RETRY")
        ));

        assertEquals("IDEMPOTENT_RETRY",
                report.recommendedStrategy());
    }

    @Test
    void shouldSelectRetryWhenOnlyRetryPasses() {

        var report = engine.evaluate(config, List.of(
                failed("BASELINE"),
                success("RETRY_ONCE"),
                failed("IDEMPOTENT_RETRY")
        ));

        assertEquals("RETRY_ONCE",
                report.recommendedStrategy());
    }

    @Test
    void shouldRejectIncompleteTournament() {

        assertThrows(IllegalStateException.class,
                () -> engine.evaluate(config, List.of(
                        failed("BASELINE"),
                        success("RETRY_ONCE")
                )));
    }

    @Test
    void shouldRejectDuplicateStrategies() {

        assertThrows(IllegalStateException.class,
                () -> engine.evaluate(config, List.of(
                        failed("BASELINE"),
                        success("RETRY_ONCE"),
                        success("RETRY_ONCE")
                )));
    }

    @Test
    void shouldRejectIncorrectOrderCount() {

        assertThrows(IllegalStateException.class,
                () -> engine.evaluate(config, List.of(
                        failed("BASELINE"),
                        success("RETRY_ONCE"),
                        new PaymentMetrics(
                                "IDEMPOTENT_RETRY",
                                100, 100, 100, 0, 0)
                )));
    }
}