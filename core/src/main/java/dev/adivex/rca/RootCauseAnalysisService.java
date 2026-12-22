package dev.adivex.rca;

import dev.adivex.incident.IncidentService;
import dev.adivex.incident.IncidentEvidenceService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class RootCauseAnalysisService {

    private final IncidentService incidentService;
    private final IncidentEvidenceService evidenceService;
    private final RootCauseAnalysisEngine analysisEngine;

    public RootCauseAnalysisService(
            IncidentService incidentService,
            IncidentEvidenceService evidenceService,
            RootCauseAnalysisEngine analysisEngine) {

        this.incidentService = incidentService;
        this.evidenceService = evidenceService;
        this.analysisEngine = analysisEngine;
    }

    @Transactional(readOnly = true)
    public Optional<RootCauseAnalysisReport> analyze(
            Long incidentId) {

        return incidentService.getIncidentById(incidentId)
                .flatMap(incident ->
                        evidenceService.getEvidence(incidentId)
                                .map(evidence ->
                                        analysisEngine.analyze(
                                                incident,
                                                evidence)));
    }
}