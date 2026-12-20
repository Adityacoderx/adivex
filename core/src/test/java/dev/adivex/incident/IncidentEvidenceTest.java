package dev.adivex.incident;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.adivex.detection.DetectedFailure;
import dev.adivex.detection.DetectionService;
import dev.adivex.detection.DetectionTransactionService;
import dev.adivex.detection.PaymentMetrics;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.EmbeddedDatabaseConnection;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Only the embedded test database gets a temporary Hibernate schema.
// The PostgreSQL Flyway migration is verified separately.
@SpringBootTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.datasource.password="
})
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.ANY,
        connection = EmbeddedDatabaseConnection.H2)
@AutoConfigureMockMvc
@Transactional
class IncidentEvidenceTest {

    private static final String EVIDENCE_URL = "/api/incidents/{id}/evidence";
    private static final PaymentMetrics RETRY =
            new PaymentMetrics("RETRY_ONCE", 100, 100, 120, 20, 0);

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private EntityManager entityManager;
    @Autowired private DetectionService detection;
    @Autowired private DetectionTransactionService transactions;
    @Autowired private IncidentService incidents;
    @Autowired private IncidentEvidenceService evidence;
    @Autowired private IncidentEvidenceJpaRepository evidenceRows;
    @Autowired private IncidentHistoryJpaRepository historyRows;

    // Force the next read to come from H2, outside the JPA first-level cache.
    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private JsonNode readEvidence(long incidentId) throws Exception {
        var result = mvc.perform(get(EVIDENCE_URL, incidentId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode rows = json.readTree(result.getResponse().getContentAsByteArray());
        assertTrue(rows.isArray());
        return rows;
    }

    @Test
    void paymentPostSavesEvidenceVisibleThroughGet() throws Exception {
        var response = mvc.perform(post("/api/detection/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(RETRY)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode detected = json.readTree(response.getResponse().getContentAsByteArray());
        assertEquals(1, detected.size());
        long incidentId = detected.get(0).required("id").asLong();
        flushAndClear();

        JsonNode rows = readEvidence(incidentId);
        assertEquals(1, rows.size());
        JsonNode row = rows.get(0);
        assertTrue(row.required("id").asLong() > 0);
        assertEquals(incidentId, row.required("incidentId").asLong());
        assertEquals("RETRY_ONCE", row.required("strategy").asText());
        assertEquals(100, row.required("expectedCharges").asInt());
        assertEquals(120, row.required("charges").asInt());
        assertEquals(20, row.required("duplicates").asInt());
        assertEquals(20, row.required("affectedCount").asInt());
        assertEquals("CRITICAL", row.required("detectedSeverity").asText());
        assertFalse(row.required("reason").asText("").isBlank());
        UUID.fromString(row.required("runId").asText());
        Instant.parse(row.required("recordedAt").asText());
    }

    @Test
    void newRunReusesActiveIncidentAndPreservesBothSnapshots() {
        Incident first = detection.detectAndCreateIncidents(RETRY).getFirst();
        flushAndClear();
        PaymentMetrics secondRun = new PaymentMetrics("RETRY_ONCE", 100, 100, 105, 5, 0);
        Incident second = detection.detectAndCreateIncidents(secondRun).getFirst();
        flushAndClear();

        assertEquals(first.id(), second.id());
        var rows = evidence.getEvidence(first.id()).orElseThrow();
        assertEquals(2, rows.size());
        assertNotEquals(rows.get(0).runId(), rows.get(1).runId());
        assertEquals(20, rows.get(0).affectedCount());
        assertEquals(5, rows.get(1).affectedCount());
        assertEquals(1, incidents.getIncidentHistory(first.id()).orElseThrow().size());
    }

    @Test
    void threeFailuresShareOneRunButKeepSeparateEvidence() {
        var metrics = new PaymentMetrics("MULTIPLE_FAILURES", 100, 80, 115, 20, 5);
        var detected = detection.detectAndCreateIncidents(metrics);
        flushAndClear();

        assertEquals(3, detected.size());
        Set<UUID> runs = new HashSet<>();
        Set<FailureType> types = new HashSet<>();
        for (Incident incident : detected) {
            var rows = evidence.getEvidence(incident.id()).orElseThrow();
            assertEquals(1, rows.size());
            var row = rows.getFirst();
            assertEquals(incident.id(), row.incidentId());
            assertEquals(incident.failureType() == FailureType.MISSING_PAYMENT ? 5 : 20,
                    row.affectedCount());
            runs.add(row.runId());
            types.add(incident.failureType());
        }
        assertEquals(Set.of(FailureType.DUPLICATE_PAYMENT, FailureType.MISSING_PAYMENT,
                FailureType.PAYMENT_TIMEOUT), types);
        assertEquals(1, runs.size());
    }

    @Test
    void healthyRunCreatesNeitherIncidentsNorEvidence() {
        var healthy = new PaymentMetrics("IDEMPOTENT_RETRY", 100, 100, 100, 0, 0);
        long before = evidenceRows.count();
        int incidentCount = incidents.getAllIncidents().size();

        assertTrue(detection.detectAndCreateIncidents(healthy).isEmpty());
        flushAndClear();
        assertEquals(before, evidenceRows.count());
        assertEquals(incidentCount, incidents.getAllIncidents().size());
    }

    @Test
    void existingIncidentWithoutEvidenceReturnsEmptyArrayAndMissingIdReturns404()
            throws Exception {
        Incident manual = incidents.createIncident(
                "manual-test", FailureType.PAYMENT_TIMEOUT, IncidentSeverity.HIGH);
        flushAndClear();

        assertEquals(0, readEvidence(manual.id()).size());
        mvc.perform(get(EVIDENCE_URL, Long.MAX_VALUE))
                .andExpect(status().isNotFound());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void duplicateEvidenceInOneRunRollsBackIncidentHistoryAndEvidence() {
        // No outer test transaction. The service must roll back its own transaction.
        long evidenceBefore = evidenceRows.count();
        long historyBefore = historyRows.count();
        int incidentsBefore = incidents.getAllIncidents().size();
        var failure = new DetectedFailure(FailureType.DUPLICATE_PAYMENT,
                IncidentSeverity.CRITICAL, "Duplicate payment charges detected", 20);

        // Deliberately attempt the same (incident_id, run_id) twice in one batch.
        assertThrows(DataIntegrityViolationException.class, () ->
                transactions.process(List.of(failure, failure), RETRY,
                        UUID.randomUUID(), Instant.now()));

        assertEquals(incidentsBefore, incidents.getAllIncidents().size());
        assertEquals(historyBefore, historyRows.count());
        assertEquals(evidenceBefore, evidenceRows.count());
    }
}
