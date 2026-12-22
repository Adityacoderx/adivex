package dev.adivex.rca;

import dev.adivex.incident.FailureType;
import dev.adivex.incident.Incident;
import dev.adivex.incident.IncidentEvidence;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Component
public class MissingPaymentRule {

    public List<RootCauseHypothesis> evaluate(
            Incident incident,
            List<IncidentEvidence> evidence) {

        if (incident.failureType() != FailureType.MISSING_PAYMENT) {
            return List.of();
        }

        List<IncidentEvidence> relevantEvidence = evidence.stream()
                .filter(e -> Objects.equals(
                        e.incidentId(), incident.id()))
                .filter(e -> e.missing() > 0)
                .toList();

        if (relevantEvidence.isEmpty()) {
            return List.of();
        }

        List<RootCauseHypothesis> hypotheses = new ArrayList<>();

        List<Long> evidenceIds = relevantEvidence.stream()
                .map(IncidentEvidence::id)
                .toList();

        hypotheses.add(new RootCauseHypothesis(
                "Incomplete payment processing",
                "One or more orders have no recorded payment charge.",
                evidenceIds,
                "Compare order records with the payment ledger.",
                "Reconcile missing transactions before attempting idempotent recovery."
        ));

        List<Long> unacknowledgedEvidenceIds =
                relevantEvidence.stream()
                        .filter(e -> e.acknowledged() < e.orders())
                        .map(IncidentEvidence::id)
                        .toList();

        if (!unacknowledgedEvidenceIds.isEmpty()) {

            hypotheses.add(new RootCauseHypothesis(
                    "Payment request interruption",
                    "Missing payments and unacknowledged orders occurred in the same run.",
                    unacknowledgedEvidenceIds,
                    "Trace individual requests and check gateway responses.",
                    "Verify transaction outcomes before retrying with idempotency protection."
            ));
        }

        return List.copyOf(hypotheses);
    }
}