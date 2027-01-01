package dev.adivex.investigation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Optional, read-only HTTP checks on a migrated local test database.
 * Use -Dtest=RunContextPostgresIT. Only cases without sample data are skipped.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1",
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:5432/adivex_migration_test?options=-c%20default_transaction_read_only%3Don",
        "spring.datasource.username=adivex_user",
        "spring.datasource.password=${ADIVEX_DB_PASSWORD}",
        "spring.datasource.hikari.read-only=true",
        "spring.flyway.enabled=false",
        "spring.sql.init.mode=never",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.show-sql=false",
        "adivex.alertmanager.enabled=false"
})
class RunContextPostgresIT {

    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;

    private record Sample(long incident, UUID run, long evidence, int orders, int charges,
                          int duplicates, int missing, Long verification, String outcome) {}

    @BeforeEach
    void checkDatabase() {
        assertEquals("adivex_migration_test", db.queryForObject("select current_database()", String.class));
        assertEquals("on", db.queryForObject("show transaction_read_only", String.class));
    }

    private Sample sample(boolean withReport) {
        var rows = db.query("""
                select e.incident_id, e.run_id, e.id, e.orders, e.charges, e.duplicates, e.missing,
                       v.id as verification_id, v.report ->> 'outcome' as outcome
                from public.incident_evidence e
                left join lateral (
                    select id, report from public.repair_verifications
                    where evidence_id = e.id order by verified_at desc, id desc limit 1
                ) v on true
                where (v.id is not null) = ?
                order by e.recorded_at desc, e.id desc limit 1
                """, (rs, i) -> new Sample(rs.getLong("incident_id"), rs.getObject("run_id", UUID.class),
                rs.getLong("id"), rs.getInt("orders"), rs.getInt("charges"), rs.getInt("duplicates"),
                rs.getInt("missing"), rs.getObject("verification_id", Long.class), rs.getString("outcome")),
                withReport);
        String kind = withReport ? "with a report" : "without a report";
        if (rows.isEmpty()) System.out.println("ADIVEX | SKIPPED | no existing run " + kind);
        assumeFalse(rows.isEmpty(), "No test evidence " + kind);
        return rows.getFirst();
    }

    private HttpResponse<String> get(HttpClient client, long incident, String run) throws Exception {
        var uri = URI.create("http://127.0.0.1:" + port + "/api/incidents/" + incident
                + "/runs/" + run + "/context");
        var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15)).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private void verify(Sample row) throws Exception {
        JsonNode body;
        try (var client = HttpClient.newHttpClient()) {
            var response = get(client, row.incident(), row.run().toString());
            assertEquals(200, response.statusCode());
            body = json.readTree(response.body());
            var again = get(client, row.incident(), row.run().toString());
            assertEquals(200, again.statusCode());
            assertEquals(body, json.readTree(again.body()), "Two reads should agree on a quiet test DB");
        }

        assertEquals(row.incident(), body.requiredAt("/incident/id").longValue());
        var evidence = body.required("evidence");
        assertEquals(row.evidence(), evidence.required("id").longValue());
        assertEquals(row.incident(), evidence.required("incidentId").longValue());
        assertEquals(row.run().toString(), evidence.required("runId").asText());
        assertEquals(row.orders(), evidence.required("orders").intValue());
        assertEquals(row.charges(), evidence.required("charges").intValue());
        assertEquals(row.duplicates(), evidence.required("duplicates").intValue());
        assertEquals(row.missing(), evidence.required("missing").intValue());
        assertEquals(1, body.requiredAt("/analysis/evidenceCount").intValue());
        for (var hypothesis : body.requiredAt("/analysis/hypotheses")) {
            assertEquals(1, hypothesis.required("evidenceIds").size());
            assertEquals(row.evidence(), hypothesis.requiredAt("/evidenceIds/0").longValue());
        }

        var outcome = body.required("verificationOutcome").asText();
        var report = body.required("latestVerification");
        if (row.verification() == null) {
            assertTrue(report.isNull());
            assertEquals("NO_REPORT", outcome);
        } else {
            assertEquals(row.verification().longValue(), report.required("verificationId").longValue());
            assertEquals(row.incident(), report.required("incidentId").longValue());
            assertEquals(row.run().toString(), report.required("runId").asText());
            assertEquals(row.evidence(), report.required("evidenceId").longValue());
            assertEquals(row.outcome(), outcome);
            assertEquals(row.outcome(), report.required("outcome").asText());
        }
        var sources = body.required("sources");
        assertEquals(report.isNull() ? 2 : 3, sources.size());
        assertSource(body, "INCIDENT", "/incident", "id");
        assertSource(body, "EVIDENCE", "/evidence", "id");
        if (!report.isNull()) assertSource(body, "REPAIR_VERIFICATION", "/latestVerification", "verificationId");
        System.out.printf("ADIVEX | HTTP 200 | incident=%d | evidence=%d | %s | sources=%d | stable reads%n",
                row.incident(), row.evidence(), outcome, sources.size());
    }

    private static void assertSource(JsonNode body, String kind, String path, String idField) {
        for (var source : body.required("sources")) {
            if (source.required("kind").asText().equals(kind)) {
                assertEquals(path, source.required("pointer").asText());
                assertEquals(body.requiredAt(path).required(idField), source.required("id"));
                return;
            }
        }
        fail("Missing source " + kind);
    }

    @Test void latestStoredReportMatchesPostgres() throws Exception {
        verify(sample(true));
    }

    @Test void missingReportStaysExplicit() throws Exception {
        verify(sample(false));
    }

    @Test void malformedAndUnknownRunsAreRejected() throws Exception {
        long incident = db.queryForObject("select coalesce(max(id), 1) from public.incidents", Long.class);
        try (var client = HttpClient.newHttpClient()) {
            assertEquals(400, get(client, incident, "not-a-uuid").statusCode());
            assertEquals(404, get(client, incident, UUID.randomUUID().toString()).statusCode());
        }
        System.out.println("ADIVEX | malformed run=400 | unknown run=404");
    }
}
