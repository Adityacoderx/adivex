package dev.adivex.rca;

import java.util.List;

public record RootCauseHypothesis(

        String possibleCause,

        String explanation,

        List<Long> evidenceIds,

        String verificationStep,

        String suggestedFix

) {
    public RootCauseHypothesis {
        evidenceIds = List.copyOf(evidenceIds);
    }
}