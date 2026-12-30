package dev.adivex.alerting;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.Comparator;
import java.util.List;

@Repository
public class AlertEventStore {

    private final JdbcTemplate jdbc;

    public AlertEventStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // The counter has no run ID. Only suggest an incident if the two-minute
    // rule window contains evidence for exactly one matching payment incident.
    private static final String INSERT = """
            INSERT INTO public.alertmanager_events
                (fingerprint, alert_name, severity, phase, starts_at, ends_at, candidate_incident_id)
            VALUES (?, ?, ?, ?, ?, ?, (
                SELECT min(i.id) FROM public.incidents i
                JOIN public.incident_evidence e ON e.incident_id = i.id
                WHERE i.service_name = 'payment-demo'
                  AND i.failure_type = ?
                  AND e.recorded_at > CAST(? AS timestamptz) - interval '2 minutes'
                  AND e.recorded_at <= ?
                HAVING count(DISTINCT i.id) = 1
            ))
            ON CONFLICT (alert_name, fingerprint, starts_at, phase) DO NOTHING
            """;

    @Transactional
    public int append(List<AlertEvent> batch) {
        // Consistent insert order for concurrent deliveries of overlapping groups.
        var ordered = batch.stream().sorted(Comparator.comparing(AlertEvent::alertName)
                .thenComparing(AlertEvent::fingerprint)
                .thenComparing(AlertEvent::startsAt)
                .thenComparing(AlertEvent::status)).toList();

        int added = 0;
        for (var alert : ordered) {
            Timestamp start = Timestamp.from(alert.startsAt());
            added += jdbc.update(INSERT, alert.fingerprint(), alert.alertName(), alert.severity(),
                    alert.status(), start, alert.endsAt() == null ? null : Timestamp.from(alert.endsAt()),
                    alert.paymentFailure() == null ? null : alert.paymentFailure().name(),
                    start, start);
        }
        return added;
    }
}
