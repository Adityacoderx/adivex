package dev.adivex.payment;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PaymentIdempotencyServiceTest {

    private static final String KEY = "demo-pay-001";
    private static final String ORDER = "ORDER-42";
    private static final long AMOUNT = 100_000L;
    private static final Instant CREATED = Instant.parse("2026-12-28T03:10:00.123456Z");
    private final PaymentLedgerRepository ledger = mock(PaymentLedgerRepository.class);
    private final PaymentIdempotencyService service = new PaymentIdempotencyService(ledger);

    private static PaymentLedgerEntity stored(String key, String orderId, long amount) {
        var entity = new PaymentLedgerEntity();
        ReflectionTestUtils.setField(entity, "id", 37L);
        ReflectionTestUtils.setField(entity, "idempotencyKey", key);
        ReflectionTestUtils.setField(entity, "orderId", orderId);
        ReflectionTestUtils.setField(entity, "amountPaise", amount);
        ReflectionTestUtils.setField(entity, "createdAt", CREATED);
        return entity;
    }

    private void expectStatus(HttpStatus status, String key, String orderId, long amount) {
        var failure = assertThrows(ResponseStatusException.class,
                () -> service.charge(key, orderId, amount));
        assertEquals(status, failure.getStatusCode());
    }

    @Test
    void insertsBeforeReadingAndReturnsTheDatabaseReceipt() {
        when(ledger.insertIfAbsent(KEY, ORDER, AMOUNT)).thenReturn(1);
        when(ledger.findByIdempotencyKey(KEY)).thenReturn(Optional.of(stored(KEY, ORDER, AMOUNT)));
        var result = service.charge(KEY, ORDER, AMOUNT);
        assertTrue(result.created());
        assertEquals(new PaymentReceipt(37L, ORDER, AMOUNT, CREATED), result.receipt());
        var calls = inOrder(ledger);
        calls.verify(ledger).insertIfAbsent(KEY, ORDER, AMOUNT);
        calls.verify(ledger).findByIdempotencyKey(KEY);
        verifyNoMoreInteractions(ledger);
    }

    @Test
    void retryReturnsTheSameReceiptEvenWithANewServiceInstance() {
        when(ledger.insertIfAbsent(KEY, ORDER, AMOUNT)).thenReturn(1, 0);
        when(ledger.findByIdempotencyKey(KEY)).thenReturn(Optional.of(stored(KEY, ORDER, AMOUNT)));
        var first = service.charge(KEY, ORDER, AMOUNT);
        var retry = new PaymentIdempotencyService(ledger).charge(KEY, ORDER, AMOUNT);
        assertTrue(first.created());
        assertFalse(retry.created());
        assertEquals(first.receipt(), retry.receipt());
    }

    @Test
    void reusedKeyWithAnotherOrderIsAConflict() {
        when(ledger.insertIfAbsent(KEY, "ORDER-43", AMOUNT)).thenReturn(0);
        when(ledger.findByIdempotencyKey(KEY)).thenReturn(Optional.of(stored(KEY, ORDER, AMOUNT)));
        expectStatus(HttpStatus.CONFLICT, KEY, "ORDER-43", AMOUNT);
    }

    @Test
    void reusedKeyWithAnotherAmountIsAConflict() {
        when(ledger.insertIfAbsent(KEY, ORDER, AMOUNT + 1)).thenReturn(0);
        when(ledger.findByIdempotencyKey(KEY)).thenReturn(Optional.of(stored(KEY, ORDER, AMOUNT)));
        expectStatus(HttpStatus.CONFLICT, KEY, ORDER, AMOUNT + 1);
    }

    @Test
    void invalidKeysNeverReachTheLedger() {
        for (String key : new String[]{null, "", " ", "a b", "a\tb", "x\ny", "k".repeat(129)}) {
            expectStatus(HttpStatus.BAD_REQUEST, key, ORDER, AMOUNT);
        }
        verifyNoInteractions(ledger);
    }

    @Test
    void invalidOrdersNeverReachTheLedger() {
        for (String order : new String[]{null, "", "  ", "bad\norder", "x".repeat(101)}) {
            expectStatus(HttpStatus.BAD_REQUEST, KEY, order, AMOUNT);
        }
        verifyNoInteractions(ledger);
    }

    @Test
    void amountsMustBePositive() {
        expectStatus(HttpStatus.BAD_REQUEST, KEY, ORDER, 0L);
        expectStatus(HttpStatus.BAD_REQUEST, KEY, ORDER, -1L);
        verifyNoInteractions(ledger);
    }

    @Test
    void acceptsMaximumLengthsAndOnePaisa() {
        String key = "k".repeat(128);
        String order = "O".repeat(100);
        when(ledger.insertIfAbsent(key, order, 1L)).thenReturn(1);
        when(ledger.findByIdempotencyKey(key)).thenReturn(Optional.of(stored(key, order, 1L)));
        assertEquals(1L, service.charge(key, order, 1L).receipt().amountPaise());
    }

    @Test
    void missingReceiptDoesNotTriggerAnotherInsert() {
        when(ledger.insertIfAbsent(KEY, ORDER, AMOUNT)).thenReturn(0);
        when(ledger.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        expectStatus(HttpStatus.SERVICE_UNAVAILABLE, KEY, ORDER, AMOUNT);
        verify(ledger, times(1)).insertIfAbsent(KEY, ORDER, AMOUNT);
    }

    @Test
    void databaseFailureIsNotReportedAsAReplay() {
        var failure = new DataAccessResourceFailureException("Ledger unavailable");
        when(ledger.insertIfAbsent(KEY, ORDER, AMOUNT)).thenThrow(failure);
        assertSame(failure, assertThrows(DataAccessResourceFailureException.class,
                () -> service.charge(KEY, ORDER, AMOUNT)));
        verify(ledger, never()).findByIdempotencyKey(anyString());
    }

    @Test
    void rejectsAnUnexpectedInsertCount() {
        when(ledger.insertIfAbsent(KEY, ORDER, AMOUNT)).thenReturn(2);
        assertThrows(IllegalStateException.class, () -> service.charge(KEY, ORDER, AMOUNT));
        verify(ledger, never()).findByIdempotencyKey(anyString());
    }

    @Test
    void inconsistentNewRowFailsInsteadOfReturningAReceipt() {
        when(ledger.insertIfAbsent(KEY, ORDER, AMOUNT)).thenReturn(1);
        when(ledger.findByIdempotencyKey(KEY)).thenReturn(Optional.of(stored(KEY, ORDER, AMOUNT + 1)));
        assertThrows(IllegalStateException.class, () -> service.charge(KEY, ORDER, AMOUNT));
    }
}
