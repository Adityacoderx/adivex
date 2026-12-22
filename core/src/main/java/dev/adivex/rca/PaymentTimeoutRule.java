package dev.adivex.rca;

import dev.adivex.incident.FailureType;
import dev.adivex.incident.Incident;
import dev.adivex.incident.IncidentEvidence;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Component
public class PaymentTimeoutRule {

    public List<RootCauseHypothesis> evaluate(
            Incident incident,
            List<IncidentEvidence> evidence) {

        if (incident.failureType() != FailureType.PAYMENT_TIMEOUT) {
            return List.of();
        }

        List<IncidentEvidence> relevantEvidence = evidence.stream()
                .filter(e -> Objects.equals(
                        e.incidentId(), incident.id()))
                .filter(e -> e.acknowledged() < e.orders())
                .toList();

        if (relevantEvidence.isEmpty()) {
            return List.of();
        }

        List<RootCauseHypothesis> hypotheses = new ArrayList<>();

        List<Long> evidenceIds = relevantEvidence.stream()
                .map(IncidentEvidence::id)
                .toList();

        hypotheses.add(new RootCauseHypothesis(
                "Delayed payment response",
                "Some payment requests did not receive acknowledgements.",
                evidenceIds,
                "Inspect request latency and gateway timeout logs.",
                "Review timeout settings and investigate downstream latency."
        ));

        List<Long> lostResponseEvidenceIds =
                relevantEvidence.stream()
                        .filter(e -> e.missing() == 0)
                        .map(IncidentEvidence::id)
                        .toList();

        if (!lostResponseEvidenceIds.isEmpty()) {

            hypotheses.add(new RootCauseHypothesis(
                    "Lost acknowledgement after successful charge",
                    "All orders were charged but some acknowledgements were missing.",
                    lostResponseEvidenceIds,
                    "Compare payment ledger entries with response delivery logs.",
                    "Verify payment status before retrying with a stable idempotency key."
            ));
        }

        return List.copyOf(hypotheses);
    }
}