package dev.adivex.incident;

public enum FailureType {
    PAYMENT_TIMEOUT,
    DUPLICATE_PAYMENT,
    DATABASE_CONNECTION_EXHAUSTION,
    HIGH_CPU_USAGE,
    SERVICE_UNAVAILABLE
}
