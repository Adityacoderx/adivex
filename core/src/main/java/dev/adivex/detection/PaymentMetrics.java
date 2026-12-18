package dev.adivex.detection;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

public record PaymentMetrics(
        String strategy,
        int orders,
        int acknowledged,
        int charges,
        int duplicates,
        int missing
        
) {
@JsonCreator(mode = JsonCreator.Mode.DELEGATING)
public static PaymentMetrics fromJson(JsonNode body) {

    if (body == null || !body.path("strategy").isTextual()) {
        throw new IllegalArgumentException(
                "Strategy must be a string");
    }

    return new PaymentMetrics(
            body.get("strategy").textValue(),
            readCount(body, "orders"),
            readCount(body, "acknowledged"),
            readCount(body, "charges"),
            readCount(body, "duplicates"),
            readCount(body, "missing"));
}

private static int readCount(JsonNode body, String name) {

    JsonNode value = body.path(name);

    if (!value.isIntegralNumber() || !value.canConvertToInt()) {
        throw new IllegalArgumentException(
                name + " must be a 32-bit integer");
    }

    return value.intValue();
}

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

        if (missing == orders && duplicates > 0) {
    throw new IllegalArgumentException(
            "Duplicates require at least one charged order");
}

        if (charges != (long) orders - missing + duplicates) {
            throw new IllegalArgumentException(
                    "Inconsistent payment metrics");
        }
    }
}