package dev.adivex.detection;

public record PaymentMetrics(
        String strategy,
        int orders,
        int acknowledged,
        int charges,
        int duplicates,
        int missing
) {

    public PaymentMetrics {

        if (strategy == null || strategy.isBlank()) {
            throw new IllegalArgumentException(
                    "Strategy is required");
        }

        if (orders <= 0) {
            throw new IllegalArgumentException(
                    "Orders must be positive");
        }

        if (acknowledged < 0 || acknowledged > orders) {
            throw new IllegalArgumentException(
                    "Invalid acknowledged count");
        }

        if (charges < 0 || duplicates < 0 || missing < 0) {
            throw new IllegalArgumentException(
                    "Metrics cannot be negative");
        }

        if (missing > orders) {
            throw new IllegalArgumentException(
                    "Missing payments cannot exceed orders");
        }

        if (charges != (long) orders - missing + duplicates) {
            throw new IllegalArgumentException(
                    "Inconsistent payment metrics");
        }
    }
}