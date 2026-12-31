package dev.adivex.alerting;

import java.time.Instant;

/** One recorded notification. The candidate links to an incident, with no claim about a specific run. */
public record StoredAlertEvent(
        long id,
        String alertName,
        String fingerprint,
        String severity,
        String phase,
        Instant startsAt,
        Instant endsAt,
        Instant receivedAt,
        long candidateIncidentId) {
}
