package dev.adivex.payment;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

// Run explicitly after Flyway V5 is installed on adivex_migration_test.
// DataJpaTest rolls back the rows inserted in each test.
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:5432/adivex_migration_test",
        "spring.datasource.username=adivex_user",
        "spring.datasource.password=${ADIVEX_DB_PASSWORD}",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=never"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PaymentLedgerPostgresIT {

    @Autowired private PaymentLedgerRepository ledger;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbc;

    private final String key = "test-" + UUID.randomUUID();

    @BeforeEach
    void checkDatabase() {
        assertEquals("adivex_migration_test",
                jdbc.queryForObject("SELECT current_database()", String.class));
    }

    @Test
    void identicalRetryKeepsOneChargeAndTheOriginalReceipt() {
        assertEquals(1, ledger.insertIfAbsent(key, "ORDER-1", 100_000L));
        var first = ledger.findByIdempotencyKey(key).orElseThrow();
        assertNotNull(first.getId());
        assertNotNull(first.getCreatedAt());

        assertEquals(0, ledger.insertIfAbsent(key, "ORDER-1", 100_000L));
        entityManager.clear();
        var retry = ledger.findByIdempotencyKey(key).orElseThrow();
        assertEquals(first.getId(), retry.getId());
        assertEquals(first.getCreatedAt(), retry.getCreatedAt());
        assertTrue(retry.matches("ORDER-1", 100_000L));
        assertEquals(1L, jdbc.queryForObject(
                "SELECT COUNT(*) FROM public.payment_ledger WHERE idempotency_key = ?",
                Long.class, key).longValue());
    }

    @Test
    void changedPayloadCannotOverwriteTheFirstCharge() {
        assertEquals(1, ledger.insertIfAbsent(key, "ORDER-1", 100_000L));
        assertEquals(0, ledger.insertIfAbsent(key, "ORDER-1", 100_001L));
        assertEquals(0, ledger.insertIfAbsent(key, "ORDER-2", 100_000L));
        entityManager.clear();
        var original = ledger.findByIdempotencyKey(key).orElseThrow();
        assertEquals("ORDER-1", original.getOrderId());
        assertEquals(100_000L, original.getAmountPaise());
        assertFalse(original.matches("ORDER-1", 100_001L));
        assertFalse(original.matches("ORDER-2", 100_000L));
    }

    @Test
    void independentKeysCreateIndependentCharges() {
        String other = "test-" + UUID.randomUUID();
        assertEquals(1, ledger.insertIfAbsent(key, "ORDER-1", 100_000L));
        assertEquals(1, ledger.insertIfAbsent(other, "ORDER-2", 50_000L));
        var first = ledger.findByIdempotencyKey(key).orElseThrow();
        var second = ledger.findByIdempotencyKey(other).orElseThrow();
        assertNotEquals(first.getId(), second.getId());
        assertTrue(second.matches("ORDER-2", 50_000L));
    }
}
