package dev.adivex.incident;

import java.time.Instant;

public record IncidentHistory(
        Long id,
        Long incidentId,
        IncidentStatus oldStatus,
        IncidentStatus newStatus,
        Instant changedAt
) {}