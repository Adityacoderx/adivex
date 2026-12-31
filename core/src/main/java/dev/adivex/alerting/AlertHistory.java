package dev.adivex.alerting;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class AlertHistory {

    private static final String FOR_INCIDENT = """
            SELECT id, alert_name, fingerprint, severity, phase,
                   starts_at, ends_at, received_at, candidate_incident_id
            FROM public.alertmanager_events
            WHERE candidate_incident_id = ?
            """;

    private static final RowMapper<StoredAlertEvent> ROW = (rs, rowNumber) -> {
        var end = rs.getTimestamp("ends_at");
        return new StoredAlertEvent(
                rs.getLong("id"),
                rs.getString("alert_name"),
                rs.getString("fingerprint"),
                rs.getString("severity"),
                rs.getString("phase"),
                rs.getTimestamp("starts_at").toInstant(),
                end == null ? null : end.toInstant(),
                rs.getTimestamp("received_at").toInstant(),
                rs.getLong("candidate_incident_id"));
    };

    private final JdbcTemplate jdbc;

    public AlertHistory(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<StoredAlertEvent> list(long incidentId, int page, int size) {
        long offset = (long) page * size;
        if (page < 0 || size < 1 || size > 100 || offset > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Use a non-negative page, size from 1 to 100 and a valid offset");
        }
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM public.incidents WHERE id = ?)",
                Boolean.class, incidentId);
        if (!Boolean.TRUE.equals(exists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found");
        }
        return jdbc.query(FOR_INCIDENT + """
                ORDER BY received_at DESC, id DESC
                LIMIT ? OFFSET ?
                """, ROW, incidentId, size, offset);
    }

    public Optional<StoredAlertEvent> find(long incidentId, long eventId) {
        return jdbc.query(FOR_INCIDENT + "AND id = ?", ROW, incidentId, eventId)
                .stream().findFirst();
    }
}
