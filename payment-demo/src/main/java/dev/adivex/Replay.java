package dev.adivex;

import dev.adivex.simulation.FailurePlan;
import dev.adivex.simulation.PaymentSimulator;
import dev.adivex.simulation.SimulationConfig;

public class Replay {

    public enum Strategy {
        BASELINE,
        RETRY_ONCE,
        IDEMPOTENT_RETRY
    }

    public record Result(
            Strategy strategy,
            int orders,
            int acknowledged,
            int charges,
            int duplicates,
            int missing) {
    }

    public static Result run(Strategy strategy) {

        return PaymentSimulator.run(
                strategy,
                FailurePlan.defaultReplay());
    }

    public static Result run(
            Strategy strategy,
            SimulationConfig config) {

        FailurePlan plan = new FailurePlan(config);

        return PaymentSimulator.run(strategy, plan);
    }

    public static void main(String[] args) {

        for (Strategy strategy : Strategy.values()) {
            System.out.println(run(strategy));
        }
    }
}