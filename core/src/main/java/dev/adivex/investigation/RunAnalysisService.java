package dev.adivex.investigation;

import dev.adivex.incident.Incident;
import dev.adivex.incident.IncidentEvidence;
import dev.adivex.incident.IncidentEvidenceRepository;
import dev.adivex.rca.RootCauseAnalysisEngine;
import dev.adivex.rca.RootCauseAnalysisReport;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RunAnalysisService {

    private final IncidentEvidenceRepository evidenceRepository;
    private final RootCauseAnalysisEngine analysisEngine;

    public RunAnalysisService(
            IncidentEvidenceRepository evidenceRepository,
            RootCauseAnalysisEngine analysisEngine) {

        this.evidenceRepository = evidenceRepository;
        this.analysisEngine = analysisEngine;
    }

    @Transactional(readOnly = true)
    public RootCauseAnalysisReport analyze(
            Incident incident,
            UUID runId) {

        IncidentEvidence evidence = evidenceRepository
                .findByIncidentIdAndRunId(incident.id(), runId)
                .orElseThrow(() -> new IllegalStateException(
                        "Evidence missing for investigation run"));

        return analysisEngine.analyze(
                incident,
                List.of(evidence));
    }
}