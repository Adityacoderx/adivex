package dev.adivex.simulation;

import dev.adivex.Replay.Result;
import dev.adivex.Replay.Strategy;

import java.util.Objects;

public final class PaymentSimulator {

    private PaymentSimulator() {
    }

    public static Result run(
            Strategy strategy,
            FailurePlan plan) {

        Objects.requireNonNull(strategy, "Strategy is required");
        Objects.requireNonNull(plan, "Failure plan is required");

        int orders = plan.orders();

        int[] chargesByOrder = new int[orders + 1];

        int acknowledged = 0;

        for (int orderId = 1; orderId <= orders; orderId++) {

            FailureScenario scenario =
                    plan.scenarioFor(orderId);

            boolean confirmed = processAttempt(
                    orderId,
                    scenario,
                    strategy,
                    chargesByOrder);

            if (!confirmed && strategy != Strategy.BASELINE) {

                confirmed = processAttempt(
                        orderId,
                        FailureScenario.NONE,
                        strategy,
                        chargesByOrder);
            }

            if (confirmed) {
                acknowledged++;
            }
        }

        int charges = 0;
        int duplicates = 0;
        int missing = 0;

        for (int orderId = 1; orderId <= orders; orderId++) {

            int count = chargesByOrder[orderId];

            charges += count;

            if (count == 0) {
                missing++;
            }

            if (count > 1) {
                duplicates += count - 1;
            }
        }

        return new Result(
                strategy,
                orders,
                acknowledged,
                charges,
                duplicates,
                missing);
    }

    private static boolean processAttempt(
            int orderId,
            FailureScenario scenario,
            Strategy strategy,
            int[] chargesByOrder) {

        if (scenario == FailureScenario.REQUEST_LOST_BEFORE_CHARGE) {
            return false;
        }

        boolean alreadyCharged = chargesByOrder[orderId] > 0;

        if (strategy != Strategy.IDEMPOTENT_RETRY
                || !alreadyCharged) {

            chargesByOrder[orderId]++;
        }

        return scenario != FailureScenario.RESPONSE_LOST_AFTER_CHARGE;
    }
}