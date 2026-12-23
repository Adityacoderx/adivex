package dev.adivex.simulation;

import dev.adivex.Replay;
import dev.adivex.Replay.Strategy;
import dev.adivex.Replay.Result;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class PaymentSimulatorTest {

    @ParameterizedTest
    @CsvSource({
        "REQUEST_LOST_BEFORE_CHARGE, BASELINE, 800, 800, 0, 200",
        "REQUEST_LOST_BEFORE_CHARGE, RETRY_ONCE, 1000, 1000, 0, 0",
        "REQUEST_LOST_BEFORE_CHARGE, IDEMPOTENT_RETRY, 1000, 1000, 0, 0",
        "RESPONSE_LOST_AFTER_CHARGE, BASELINE, 800, 1000, 0, 0",
        "RESPONSE_LOST_AFTER_CHARGE, RETRY_ONCE, 1000, 1200, 200, 0",
        "RESPONSE_LOST_AFTER_CHARGE, IDEMPOTENT_RETRY, 1000, 1000, 0, 0"
    })
    void shouldSimulateAllStrategies(
            FailureScenario scenario,
            Strategy strategy,
            int acknowledged,
            int charges,
            int duplicates,
            int missing) {

        SimulationConfig config = new SimulationConfig(
                1000, 20, scenario, 42L);

        Result actual = Replay.run(strategy, config);

        Result expected = new Result(
                strategy,
                1000,
                acknowledged,
                charges,
                duplicates,
                missing);

        assertEquals(expected, actual);
    }

    @Test
    void shouldGenerateSameFailurePlanForSameSeed() {

        SimulationConfig config = new SimulationConfig(
                1000,
                20,
                FailureScenario.RESPONSE_LOST_AFTER_CHARGE,
                42L);

        FailurePlan first = new FailurePlan(config);
        FailurePlan second = new FailurePlan(config);

        int affected = 0;

        for (int i = 1; i <= config.orders(); i++) {

            assertEquals(
                    first.scenarioFor(i),
                    second.scenarioFor(i));

            if (first.scenarioFor(i) != FailureScenario.NONE) {
                affected++;
            }
        }

        assertEquals(200, affected);
    }

    @Test
    void shouldHandleZeroFailureRate() {

        SimulationConfig config = new SimulationConfig(
                1000,
                0,
                FailureScenario.NONE,
                42L);

        Result result = Replay.run(
                Strategy.BASELINE, config);

        assertEquals(1000, result.acknowledged());
        assertEquals(1000, result.charges());
        assertEquals(0, result.duplicates());
        assertEquals(0, result.missing());
    }

    @Test
    void shouldHandleCompleteFailure() {

        SimulationConfig config = new SimulationConfig(
                1000,
                100,
                FailureScenario.REQUEST_LOST_BEFORE_CHARGE,
                42L);

        Result result = Replay.run(
                Strategy.BASELINE, config);

        assertEquals(0, result.acknowledged());
        assertEquals(0, result.charges());
        assertEquals(1000, result.missing());
    }

    @Test
    void shouldRejectInvalidFailureRate() {

        assertThrows(IllegalArgumentException.class,
                () -> new SimulationConfig(
                        100,
                        101,
                        FailureScenario.RESPONSE_LOST_AFTER_CHARGE,
                        42L));
    }

    @Test
    void shouldRejectInvalidOrderCount() {

        assertThrows(IllegalArgumentException.class,
                () -> new SimulationConfig(
                        0,
                        20,
                        FailureScenario.REQUEST_LOST_BEFORE_CHARGE,
                        42L));
    }

    @Test
    void shouldRejectInvalidOrderId() {

        FailurePlan plan = FailurePlan.defaultReplay();

        assertThrows(IllegalArgumentException.class,
                () -> plan.scenarioFor(0));

        assertThrows(IllegalArgumentException.class,
                () -> plan.scenarioFor(101));
    }

    @Test
    void shouldPreserveOriginalFailurePattern() {

        FailurePlan plan = FailurePlan.defaultReplay();

        for (int i = 1; i <= 100; i++) {

            FailureScenario expected = i % 5 == 0
                    ? FailureScenario.RESPONSE_LOST_AFTER_CHARGE
                    : FailureScenario.NONE;

            assertEquals(expected, plan.scenarioFor(i));
        }
    }
}