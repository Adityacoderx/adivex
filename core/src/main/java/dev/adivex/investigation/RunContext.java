package dev.adivex.investigation;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.adivex.incident.Incident;
import dev.adivex.incident.IncidentEvidence;
import dev.adivex.rca.RootCauseAnalysisReport;
import dev.adivex.repair.SavedRepairVerification;

import java.util.ArrayList;
import java.util.List;

/** Current incident state, one observation, derived hypotheses and optional simulation proof. */
public record RunContext(
        Incident incident,
        IncidentEvidence evidence,
        RootCauseAnalysisReport analysis,
        SavedRepairVerification latestVerification) {

    public record Source(String kind, long id, String pointer) {}

    @JsonProperty("verificationOutcome")
    public String verificationOutcome() {
        return latestVerification == null
                ? "NO_REPORT"
                : latestVerification.report().outcome().name();
    }

    // These JSON Pointers identify stored records in this response. A hypothesis is derived.
    @JsonProperty("sources")
    public List<Source> sources() {
        var sources = new ArrayList<Source>();
        sources.add(new Source("INCIDENT", incident.id(), "/incident"));
        sources.add(new Source("EVIDENCE", evidence.id(), "/evidence"));
        if (latestVerification != null) {
            sources.add(new Source("REPAIR_VERIFICATION",
                    latestVerification.verificationId(), "/latestVerification"));
        }
        return List.copyOf(sources);
    }
}
