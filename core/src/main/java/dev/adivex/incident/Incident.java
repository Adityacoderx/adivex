package dev.adivex.incident;

import java.time.Instant;

public record Incident(
        Long id,
        String serviceName,
        FailureType failureType,
        IncidentSeverity severity,
        IncidentStatus status,
        Instant createdAt) {
    public Incident withStatus(IncidentStatus newStatus) {

        boolean allowed = switch (status) {
            case OPEN -> newStatus == IncidentStatus.INVESTIGATING;
            case INVESTIGATING -> newStatus == IncidentStatus.RESOLVED;
            case RESOLVED -> newStatus == IncidentStatus.CLOSED;
            case CLOSED -> false;
        };

        if (!allowed) {
            throw new IllegalArgumentException(
                    "Invalid status transition: " + status + " -> " + newStatus);
        }

        return new Incident(
                id,
                serviceName,
                failureType,
                severity,
                newStatus,
                createdAt);
    }
}
