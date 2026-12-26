package dev.adivex.repair;

import dev.adivex.incident.IncidentEvidence;
import dev.adivex.incident.IncidentEvidenceRepository;
import dev.adivex.tournament.TournamentReport;
import dev.adivex.tournament.TournamentService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class RepairVerificationService {

    private final IncidentEvidenceRepository evidenceRepository;
    private final TournamentService tournamentService;
    private final RepairVerificationEngine engine;
    private final RepairVerificationHistory history;

    public RepairVerificationService(
            IncidentEvidenceRepository evidenceRepository,
            TournamentService tournamentService,
            RepairVerificationEngine engine,
            RepairVerificationHistory history) {
        this.evidenceRepository = evidenceRepository;
        this.tournamentService = tournamentService;
        this.engine = engine;
        this.history = history;
    }

    public SavedRepairVerification verify(Long incidentId, UUID runId) {
        var evidence = requireEvidence(incidentId, runId);
        var tournament = tournamentService.run(evidence.simulationConfig());
        return verifyAndSave(evidence, tournament);
    }

    public SavedRepairVerification verifyWithTournament(
            Long incidentId, UUID runId, TournamentReport tournament) {

        var evidence = requireEvidence(incidentId, runId);
        return verifyAndSave(evidence, tournament);
    }

    private IncidentEvidence requireEvidence(Long incidentId, UUID runId) {
        var evidence = evidenceRepository.findByIncidentIdAndRunId(incidentId, runId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No evidence for this incident and run"));

        if (evidence.simulationConfig() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This evidence has no simulation configuration. Start a new simulation.");
        }
        return evidence;
    }

    private SavedRepairVerification verifyAndSave(
            IncidentEvidence evidence, TournamentReport tournament) {

        RepairVerificationReport report;
        try {
            report = engine.verify(evidence, tournament);
        } catch (IllegalArgumentException invalidReport) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Inconsistent simulation results", invalidReport);
        }
        return history.append(report);
    }
}
