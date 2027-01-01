package dev.adivex.investigation;

import dev.adivex.incident.IncidentEvidenceRepository;
import dev.adivex.incident.IncidentService;
import dev.adivex.rca.RootCauseAnalysisEngine;
import dev.adivex.repair.RunVerificationReader;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class RunContextService {

    private final IncidentService incidents;
    private final IncidentEvidenceRepository evidence;
    private final RootCauseAnalysisEngine analysis;
    private final RunVerificationReader verifications;

    public RunContextService(IncidentService incidents, IncidentEvidenceRepository evidence,
                             RootCauseAnalysisEngine analysis, RunVerificationReader verifications) {
        this.incidents = incidents;
        this.evidence = evidence;
        this.analysis = analysis;
        this.verifications = verifications;
    }

    @Transactional(readOnly = true)
    public RunContext read(Long incidentId, UUID runId) {
        var incident = incidents.getIncidentById(incidentId)
                .orElseThrow(RunContextService::missing);
        var observation = evidence.findByIncidentIdAndRunId(incidentId, runId)
                .orElseThrow(RunContextService::missing);
        var latest = verifications.latestForEvidence(observation.id()).orElse(null);
        if (latest != null) {
            // A JSONB report repeats the relational identifiers. Check them before returning it.
            var report = latest.report();
            if (!incidentId.equals(report.incidentId()) || !runId.equals(report.runId())
                    || !observation.id().equals(report.evidenceId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Verification does not match the requested evidence");
            }
        }
        return new RunContext(incident, observation,
                analysis.analyze(incident, List.of(observation)), latest);
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "No evidence for that incident and run");
    }
}
