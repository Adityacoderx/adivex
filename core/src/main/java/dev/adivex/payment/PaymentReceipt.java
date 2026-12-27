package dev.adivex.payment;

import java.time.Instant;

// Only persisted values belong in a receipt, so an identical retry gets the
// original payment ID and timestamp. The idempotency key stays in the ledger.
public record PaymentReceipt(
        long paymentId,
        String orderId,
        long amountPaise,
        Instant createdAt
) {
    static PaymentReceipt from(PaymentLedgerEntity payment) {
        return new PaymentReceipt(
                payment.getId(),
                payment.getOrderId(),
                payment.getAmountPaise(),
                payment.getCreatedAt());
    }
}
