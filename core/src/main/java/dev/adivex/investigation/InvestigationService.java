package dev.adivex.investigation;

import dev.adivex.detection.DetectionService;
import dev.adivex.incident.Incident;
import dev.adivex.rca.RootCauseAnalysisReport;
import dev.adivex.repair.RepairVerificationService;
import dev.adivex.tournament.TournamentConfig;
import dev.adivex.tournament.TournamentService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

@Service
public class InvestigationService {

    private final DetectionService detection;
    private final RunAnalysisService analysis;
    private final TournamentService tournaments;
    private final RepairVerificationService verification;
    private final TransactionTemplate reportWrites;

    public InvestigationService(
            DetectionService detection,
            RunAnalysisService analysis,
            TournamentService tournaments,
            RepairVerificationService verification,
            PlatformTransactionManager transactionManager) {

        this.detection = detection;
        this.analysis = analysis;
        this.tournaments = tournaments;
        this.verification = verification;
        this.reportWrites = new TransactionTemplate(transactionManager);
    }

    public InvestigationReport investigate(String strategy, TournamentConfig config) {
        var run = detection.detectFromSimulation(strategy, config);

        if (run.incidents().isEmpty()) {
            return new InvestigationReport(
                    run.runId(), run.simulationConfig(), run.metrics(), null, List.of());
        }

        var findings = run.incidents().stream()
                .map(incident -> new Finding(
                        incident, analysis.analyze(incident, run.runId())))
                .toList();

        // Make all simulator calls before opening the report write transaction.
        var tournament = tournaments.run(run.simulationConfig());

        // One transaction for every verification in this run. Detection and its
        // evidence have already been saved independently by DetectionService.
        return reportWrites.execute(status -> {
            var results = findings.stream()
                    .map(finding -> new InvestigationReport.IncidentResult(
                            finding.incident(),
                            finding.analysis(),
                            verification.verifyWithTournament(
                                    finding.incident().id(), run.runId(), tournament)))
                    .toList();

            return new InvestigationReport(
                    run.runId(), run.simulationConfig(), run.metrics(), tournament, results);
        });
    }

    private record Finding(Incident incident, RootCauseAnalysisReport analysis) {}
}
