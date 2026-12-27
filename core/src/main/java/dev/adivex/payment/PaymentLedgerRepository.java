package dev.adivex.payment;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public interface PaymentLedgerRepository extends Repository<PaymentLedgerEntity, Long> {

    // The service owns the transaction. An existing key returns 0 even when
    // the payload differs, so the caller must compare the stored order and amount.
    @Transactional(propagation = Propagation.MANDATORY)
    @Modifying
    @Query(value = """
            INSERT INTO public.payment_ledger (idempotency_key, order_id, amount_paise)
            VALUES (:key, :orderId, :amountPaise)
            ON CONFLICT (idempotency_key) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("key") String key,
                       @Param("orderId") String orderId,
                       @Param("amountPaise") long amountPaise);

    // Use a separate statement after the insert at READ COMMITTED so a
    // concurrent winner that committed while the insert waited is visible.
    Optional<PaymentLedgerEntity> findByIdempotencyKey(String idempotencyKey);
}
