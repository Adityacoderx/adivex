package dev.adivex.tournament;

public record TournamentConfig(

        int orders,
        int failureRatePercent,
        Scenario scenario,
        long seed

) {

    public enum Scenario {
        NONE,
        REQUEST_LOST_BEFORE_CHARGE,
        RESPONSE_LOST_AFTER_CHARGE
    }

    public TournamentConfig {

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
                    "Scenario is required");
        }

        if (scenario == Scenario.NONE
                && failureRatePercent != 0) {
            throw new IllegalArgumentException(
                    "NONE scenario requires zero failure rate");
        }
    }
}