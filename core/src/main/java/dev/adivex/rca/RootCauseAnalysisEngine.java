package dev.adivex.rca;

import dev.adivex.incident.Incident;
import dev.adivex.incident.IncidentEvidence;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

@Component
public class RootCauseAnalysisEngine {

    private final DuplicatePaymentRule duplicatePaymentRule;
    private final MissingPaymentRule missingPaymentRule;
    private final PaymentTimeoutRule paymentTimeoutRule;

    public RootCauseAnalysisEngine(
            DuplicatePaymentRule duplicatePaymentRule,
            MissingPaymentRule missingPaymentRule,
            PaymentTimeoutRule paymentTimeoutRule) {

        this.duplicatePaymentRule = duplicatePaymentRule;
        this.missingPaymentRule = missingPaymentRule;
        this.paymentTimeoutRule = paymentTimeoutRule;
    }

    public RootCauseAnalysisReport analyze(
            Incident incident,
            List<IncidentEvidence> evidence) {

        List<IncidentEvidence> relevantEvidence = evidence.stream()
                .filter(e -> Objects.equals(
                        e.incidentId(), incident.id()))
                .toList();

        List<RootCauseHypothesis> hypotheses;

        switch (incident.failureType()) {

            case DUPLICATE_PAYMENT ->
                    hypotheses = duplicatePaymentRule.evaluate(
                            incident, relevantEvidence);

            case MISSING_PAYMENT ->
                    hypotheses = missingPaymentRule.evaluate(
                            incident, relevantEvidence);

            case PAYMENT_TIMEOUT ->
                    hypotheses = paymentTimeoutRule.evaluate(
                            incident, relevantEvidence);

            default -> {
                return new RootCauseAnalysisReport(
                        incident.id(),
                        incident.serviceName(),
                        incident.failureType(),
                        AnalysisStatus.UNSUPPORTED_FAILURE_TYPE,
                        "No analysis rule available for this failure type.",
                        relevantEvidence.size(),
                        List.of()
                );
            }
        }

        if (hypotheses.isEmpty()) {

            return new RootCauseAnalysisReport(
                    incident.id(),
                    incident.serviceName(),
                    incident.failureType(),
                    AnalysisStatus.INSUFFICIENT_EVIDENCE,
                    "Insufficient evidence to generate a hypothesis.",
                    relevantEvidence.size(),
                    List.of()
            );
        }

        return new RootCauseAnalysisReport(
                incident.id(),
                incident.serviceName(),
                incident.failureType(),
                AnalysisStatus.HYPOTHESES_AVAILABLE,
                "Identified " + hypotheses.size()
                        + " possible causes requiring verification.",
                relevantEvidence.size(),
                hypotheses
        );
    }
}