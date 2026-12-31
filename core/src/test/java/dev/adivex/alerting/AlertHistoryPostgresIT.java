package dev.adivex.alerting;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

// Opt-in V6 tests. Each test rolls back the rows it creates.
@JdbcTest(properties = {
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:5432/adivex_migration_test",
        "spring.datasource.username=adivex_user",
        "spring.datasource.password=${ADIVEX_DB_PASSWORD}",
        "spring.flyway.enabled=false",
        "spring.sql.init.mode=never"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(AlertHistory.class)
class AlertHistoryPostgresIT {

    @Autowired JdbcTemplate jdbc;
    @Autowired AlertHistory history;

    private final Instant start = Instant.parse("2026-01-01T00:00:00.123456Z");
    private final String fingerprint = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    private long first;
    private long second;

    @BeforeEach
    void setUp() {
        assertEquals("adivex_migration_test", jdbc.queryForObject("SELECT current_database()", String.class));
        first = incident();
        second = incident();
    }

    private long incident() {
        return jdbc.queryForObject("""
                INSERT INTO public.incidents (service_name, failure_type, severity, status, created_at)
                VALUES ('payment-demo', 'DUPLICATE_PAYMENT', 'CRITICAL', 'RESOLVED', ?)
                RETURNING id
                """, Long.class, Timestamp.from(start));
    }

    private long add(Long candidate, String phase, int occurrence, int receivedAfter) {
        Instant at = start.plusSeconds(occurrence);
        Timestamp end = "resolved".equals(phase) ? Timestamp.from(at.plusSeconds(120)) : null;
        return jdbc.queryForObject("""
                INSERT INTO public.alertmanager_events (alert_name, fingerprint, severity, phase,
                        starts_at, ends_at, received_at, candidate_incident_id)
                VALUES ('AdivexDuplicateCharges', ?, 'critical', ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, fingerprint, phase, Timestamp.from(at), end,
                Timestamp.from(start.plusSeconds(receivedAfter)), candidate);
    }

    @Test
    void preservesTheTwoPhasesAndPostgresMicroseconds() {
        long firing = add(first, "firing", 0, 5);
        long resolved = add(first, "resolved", 0, 130);
        var events = history.list(first, 0, 20);
        assertEquals(2, events.size());
        assertEquals(resolved, events.getFirst().id());
        assertEquals(start.plusSeconds(120), events.getFirst().endsAt());
        assertEquals(start.plusSeconds(130), events.getFirst().receivedAt());
        assertEquals(start, events.getLast().startsAt());
        assertNull(events.getLast().endsAt());
        assertEquals(events.getLast(), history.find(first, firing).orElseThrow());
    }

    @Test
    void sortsByReceiptTimeThenIdEvenWhenDeliveriesArriveOutOfOrder() {
        long earlierId = add(first, "resolved", 0, 150);
        long laterId = add(first, "firing", 0, 150);
        long oldest = add(first, "firing", 30, 60);
        assertEquals(laterId, history.list(first, 0, 1).getFirst().id());
        assertEquals(earlierId, history.list(first, 1, 1).getFirst().id());
        assertEquals(oldest, history.list(first, 2, 1).getFirst().id());
        assertTrue(history.list(first, 3, 1).isEmpty());
    }

    @Test
    void excludesUnlinkedEventsAndOtherIncidentsEvenWithTheSameFingerprint() {
        long other = add(second, "firing", 0, 1);
        long unlinked = add(null, "firing", 300, 301);
        assertTrue(history.list(first, 0, 100).isEmpty());
        assertTrue(history.find(first, other).isEmpty());
        assertTrue(history.find(first, unlinked).isEmpty());
        assertEquals(1, history.list(second, 0, 100).size());
        assertEquals(other, history.find(second, other).orElseThrow().id());
    }
}
