package dev.adivex.simulation;

public record SimulationConfig(

        int orders,
        int failureRatePercent,
        FailureScenario scenario,
        long seed

) {

    public SimulationConfig {

        if (orders <= 0 || orders > 100_000) {
            throw new IllegalArgumentException(
                    "Orders must be between 1 and 100000");
        }

        if (failureRatePercent < 0 || failureRatePercent > 100) {
            throw new IllegalArgumentException(
                    "Failure rate must be between 0 and 100");
        }

        if (scenario == null) {
            throw new IllegalArgumentException(
                    "Failure scenario is required");
        }

        if (scenario == FailureScenario.NONE
                && failureRatePercent != 0) {
            throw new IllegalArgumentException(
                    "NONE scenario requires zero failure rate");
        }
    }

    public int failureCount() {
        return (int) Math.round(
                (long) orders * failureRatePercent / 100.0);
    }
}