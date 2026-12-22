package dev.adivex.rca;

import dev.adivex.incident.FailureType;
import java.util.List;

public record RootCauseAnalysisReport(

        Long incidentId,

        String serviceName,

        FailureType failureType,

        AnalysisStatus analysisStatus,

        String summary,

        int evidenceCount,

        List<RootCauseHypothesis> hypotheses

) {
    public RootCauseAnalysisReport {
        hypotheses = List.copyOf(hypotheses);
    }
}