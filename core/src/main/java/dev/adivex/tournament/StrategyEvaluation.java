package dev.adivex.tournament;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.adivex.detection.PaymentMetrics;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public record StrategyEvaluation(

        PaymentMetrics metrics,
        int expectedOrders

) {

    public StrategyEvaluation {

        Objects.requireNonNull(metrics, "Metrics are required");

        if (expectedOrders <= 0) {
            throw new IllegalArgumentException(
                    "Expected orders must be positive");
        }
    }

    @JsonProperty("failedChecks")
    public List<String> failedChecks() {

        List<String> failures = new ArrayList<>();

        if (metrics.orders() != expectedOrders) {
            failures.add("ORDER_COUNT_MISMATCH");
        }

        if (metrics.acknowledged() != expectedOrders) {
            failures.add("INCOMPLETE_ACKNOWLEDGEMENTS");
        }

        if (metrics.charges() != expectedOrders) {
            failures.add("CHARGE_COUNT_MISMATCH");
        }

        if (metrics.duplicates() > 0) {
            failures.add("DUPLICATE_PAYMENTS");
        }

        if (metrics.missing() > 0) {
            failures.add("MISSING_PAYMENTS");
        }

        return List.copyOf(failures);
    }

    @JsonProperty("passed")
    public boolean passed() {
        return failedChecks().isEmpty();
    }
}