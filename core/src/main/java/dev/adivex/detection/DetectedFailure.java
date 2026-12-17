package dev.adivex.detection;

import dev.adivex.incident.FailureType;
import dev.adivex.incident.IncidentSeverity;

public record DetectedFailure(
        FailureType failureType,
        IncidentSeverity severity,
        String reason,
        int affectedCount
) {}