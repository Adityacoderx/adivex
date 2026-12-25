package dev.adivex.repair;

import dev.adivex.incident.IncidentEvidenceRepository;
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
        var evidence = evidenceRepository.findByIncidentIdAndRunId(incidentId, runId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No evidence for this incident and run"));

        var config = evidence.simulationConfig();
        if (config == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This evidence has no simulation configuration. Start a new simulation.");
        }

        // The read transaction has finished before the calls to payment-demo.
        var tournament = tournamentService.run(config);
        RepairVerificationReport report;
        try {
            report = engine.verify(evidence, tournament);
        } catch (IllegalArgumentException invalidReport) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Inconsistent simulation results", invalidReport);
        }

        // Only a completed result reaches the short database write transaction.
        return history.append(report);
    }
}
