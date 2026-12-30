package dev.adivex.alerting;

import dev.adivex.incident.FailureType;

import java.time.Instant;

// A single transition, not the status of the whole webhook group.
public record AlertEvent(
        String fingerprint,
        String alertName,
        String severity,
        String status,
        Instant startsAt,
        Instant endsAt,
        FailureType paymentFailure) {
}
