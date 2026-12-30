package dev.adivex.alerting;

import dev.adivex.incident.FailureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

// Run explicitly after Flyway V6 on the test database. JdbcTest rolls back each test.
@JdbcTest(properties = {
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:5432/adivex_migration_test",
        "spring.datasource.username=adivex_user",
        "spring.datasource.password=${ADIVEX_DB_PASSWORD}",
        "spring.flyway.enabled=false",
        "spring.sql.init.mode=never"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(AlertEventStore.class)
class AlertEventStorePostgresIT {
    @Autowired JdbcTemplate jdbc;
    @Autowired AlertEventStore store;

    private final String key = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    private final Instant start = Instant.parse("2025-03-01T12:00:00Z");

    @BeforeEach
    void checkDatabase() {
        assertEquals("adivex_migration_test", jdbc.queryForObject("select current_database()", String.class));
    }

    private AlertEvent event(String status, Instant at) {
        return new AlertEvent(key, "AdivexMissingCharges", "critical", status, at,
                "resolved".equals(status) ? at.plusSeconds(125) : null, FailureType.MISSING_PAYMENT);
    }

    private long paymentEvidence(Instant at) {
        var time = Timestamp.from(at);
        long id = jdbc.queryForObject("""
                INSERT INTO public.incidents (service_name, failure_type, severity, status, created_at)
                VALUES ('payment-demo','MISSING_PAYMENT','HIGH','RESOLVED',?) RETURNING id
                """, Long.class, time);
        jdbc.update("""
                INSERT INTO public.incident_evidence
                    (incident_id,run_id,strategy,orders,acknowledged,charges,duplicates,missing,
                     affected_count,reason,detected_severity,recorded_at)
                VALUES (?,?,'BASELINE',10,9,9,0,1,1,'local test','HIGH',?)
                """, id, UUID.randomUUID(), time);
        return id;
    }

    private Long candidate() {
        return jdbc.queryForObject("""
                SELECT candidate_incident_id FROM public.alertmanager_events WHERE fingerprint=?
                """, Long.class, key);
    }

    @Test
    void duplicateDeliveriesCollapseButPhasesAndNewOccurrencesRemainSeparate() {
        var fire = event("firing", start);
        var resolve = event("resolved", start);
        assertEquals(1, store.append(List.of(resolve, resolve)));
        assertEquals(1, store.append(List.of(fire, resolve)));
        assertEquals(0, store.append(List.of(fire, resolve)));
        assertEquals(1, store.append(List.of(event("firing", start.plusSeconds(300)))));
        assertEquals(3, jdbc.queryForObject(
                "select count(*) from public.alertmanager_events where fingerprint=?", Integer.class, key));
    }

    @Test
    void linksOneMatchingCandidateWithoutChangingItsStatus() {
        long id = paymentEvidence(start.minusSeconds(30));
        paymentEvidence(start.minusSeconds(121));
        paymentEvidence(start.plusSeconds(1));
        assertEquals(1, store.append(List.of(event("firing", start))));
        assertEquals(id, candidate());
        assertEquals("RESOLVED", jdbc.queryForObject(
                "select status from public.incidents where id=?", String.class, id));
    }

    @Test
    void doesNotGuessWhenTwoIncidentsMatch() {
        paymentEvidence(start.minusSeconds(15));
        paymentEvidence(start.minusSeconds(60));
        assertEquals(1, store.append(List.of(event("firing", start))));
        assertNull(candidate());
    }

    @Test
    void infrastructureAlertCannotLinkToPaymentEvidence() {
        paymentEvidence(start.minusSeconds(15));
        var core = new AlertEvent(key, "AdivexCoreUnavailable", "critical", "firing", start, null, null);
        assertEquals(1, store.append(List.of(core)));
        assertNull(candidate());
    }
}
