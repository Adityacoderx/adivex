package dev.adivex.repair;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.time.Instant;

/** Keep the original verify response fields at the top level. */
public record SavedRepairVerification(
        Long verificationId,
        Instant verifiedAt,
        @JsonUnwrapped RepairVerificationReport report
) {}
