package dev.adivex.rca;

import dev.adivex.incident.FailureType;
import dev.adivex.incident.Incident;
import dev.adivex.incident.IncidentEvidence;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Component
public class DuplicatePaymentRule {

    public List<RootCauseHypothesis> evaluate(
            Incident incident,
            List<IncidentEvidence> evidence) {

        if (incident.failureType() != FailureType.DUPLICATE_PAYMENT) {
            return List.of();
        }

        List<IncidentEvidence> relevantEvidence = evidence.stream()
                .filter(e -> Objects.equals(
                        e.incidentId(), incident.id()))
                .filter(e -> e.duplicates() > 0)
                .toList();

        if (relevantEvidence.isEmpty()) {
            return List.of();
        }

        List<RootCauseHypothesis> hypotheses = new ArrayList<>();

        List<Long> retryEvidenceIds = relevantEvidence.stream()
                .filter(e -> "RETRY_ONCE".equals(e.strategy()))
                .map(IncidentEvidence::id)
                .toList();

        if (!retryEvidenceIds.isEmpty()) {

            hypotheses.add(new RootCauseHypothesis(
                    "Non-idempotent payment retry",
                    "Duplicate charges were observed during retry operations.",
                    retryEvidenceIds,
                    "Check whether retries reused the same idempotency key.",
                    "Use a stable idempotency key for each payment operation."
            ));
        }

        List<Long> evidenceIds = relevantEvidence.stream()
                .map(IncidentEvidence::id)
                .toList();

        hypotheses.add(new RootCauseHypothesis(
                "Duplicate payment submission",
                "Multiple submissions for the same order could explain the duplicate charges.",
                evidenceIds,
                "Compare request logs and order identifiers.",
                "Deduplicate payment submissions using a unique operation identifier."
        ));

        return List.copyOf(hypotheses);
    }
}