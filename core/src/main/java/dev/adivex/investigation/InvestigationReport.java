package dev.adivex.investigation;

import dev.adivex.detection.PaymentMetrics;
import dev.adivex.incident.Incident;
import dev.adivex.rca.RootCauseAnalysisReport;
import dev.adivex.repair.SavedRepairVerification;
import dev.adivex.tournament.TournamentConfig;
import dev.adivex.tournament.TournamentReport;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record InvestigationReport(

        UUID runId,
        TournamentConfig simulationConfig,
        PaymentMetrics metrics,
        TournamentReport tournament,
        List<IncidentResult> incidents

) {

    public InvestigationReport {

        Objects.requireNonNull(runId, "Run ID is required");
        Objects.requireNonNull(simulationConfig, "Config is required");
        Objects.requireNonNull(metrics, "Metrics are required");

        incidents = List.copyOf(incidents);

        if (metrics.orders() != simulationConfig.orders()) {
            throw new IllegalArgumentException(
                    "Simulation order count mismatch");
        }

        if (incidents.isEmpty() && tournament != null) {
            throw new IllegalArgumentException(
                    "Healthy runs do not require a tournament");
        }

        if (!incidents.isEmpty() && tournament == null) {
            throw new IllegalArgumentException(
                    "Detected incidents require a tournament");
        }

        if (tournament != null
                && !simulationConfig.equals(tournament.config())) {

            throw new IllegalArgumentException(
                    "Tournament configuration mismatch");
        }

        for (IncidentResult result : incidents) {

            var report = result.verification().report();

            if (!runId.equals(report.runId())) {
                throw new IllegalArgumentException(
                        "Verification run ID mismatch");
            }

            if (!simulationConfig.equals(report.simulationConfig())
                    || !metrics.equals(report.before())) {

                throw new IllegalArgumentException(
                        "Verification evidence mismatch");
            }
        }
    }

    public record IncidentResult(

            Incident incident,
            RootCauseAnalysisReport analysis,
            SavedRepairVerification verification

    ) {

        public IncidentResult {

            Objects.requireNonNull(incident);
            Objects.requireNonNull(analysis);
            Objects.requireNonNull(verification);
            Objects.requireNonNull(verification.report());

            if (!incident.id().equals(analysis.incidentId())
                    || !incident.id().equals(
                            verification.report().incidentId())) {

                throw new IllegalArgumentException(
                        "Incident ID mismatch");
            }
        }
    }
}