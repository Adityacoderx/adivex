package dev.adivex.payment;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PaymentIdempotencyService {

    public record Result(PaymentReceipt receipt, boolean created) {}

    private final PaymentLedgerRepository ledger;

    public PaymentIdempotencyService(PaymentLedgerRepository ledger) {
        this.ledger = ledger;
    }

    // The ledger row itself represents the simulated charge. No external
    // payment processor is called inside this transaction.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result charge(String key, String orderId, long amountPaise) {
        validate(key, orderId, amountPaise);

        int inserted = ledger.insertIfAbsent(key, orderId, amountPaise);
        if (inserted != 0 && inserted != 1) {
            throw new IllegalStateException("Unexpected payment ledger update count");
        }

        // This second statement can see a concurrent transaction that won
        // the unique key while our INSERT was waiting.
        var payment = ledger.findByIdempotencyKey(key)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Payment receipt unavailable. Retry with the same idempotency key."));

        if (!payment.matches(orderId, amountPaise)) {
            if (inserted == 1) {
                throw new IllegalStateException("Stored payment differs from the submitted payment");
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This idempotency key was already used for a different order or amount.");
        }

        return new Result(PaymentReceipt.from(payment), inserted == 1);
    }

    private static void validate(String key, String orderId, long amountPaise) {
        if (key == null || key.isEmpty() || key.length() > 128
                || key.chars().anyMatch(c -> c < 33 || c > 126)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Idempotency-Key must contain 1 to 128 visible ASCII characters.");
        }

        if (orderId == null || orderId.isBlank()
                || orderId.codePointCount(0, orderId.length()) > 100
                || orderId.codePoints().anyMatch(c -> Character.isISOControl(c)
                        || Character.getType(c) == Character.SURROGATE)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Order ID must be non-blank and contain at most 100 characters without controls.");
        }

        if (amountPaise <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Amount in paise must be positive.");
        }
    }
}
