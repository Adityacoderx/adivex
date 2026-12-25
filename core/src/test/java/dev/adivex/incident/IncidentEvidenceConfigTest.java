package dev.adivex.incident;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.adivex.detection.DetectedFailure;
import dev.adivex.detection.PaymentMetrics;
import dev.adivex.tournament.TournamentConfig;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.EmbeddedDatabaseConnection;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

import static dev.adivex.tournament.TournamentConfig.Scenario.RESPONSE_LOST_AFTER_CHARGE;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class IncidentEvidenceConfigTest {

    private static final PaymentMetrics METRICS =
            new PaymentMetrics("RETRY_ONCE", 2000, 2000, 2300, 300, 0);
    private static final DetectedFailure FAILURE =
            new DetectedFailure(FailureType.DUPLICATE_PAYMENT,
                    IncidentSeverity.CRITICAL, "Duplicate payment charges detected", 300);
    private static final Instant RECORDED_AT = Instant.parse("2026-12-25T10:00:00Z");

    @Autowired private IncidentService incidents;
    @Autowired private IncidentEvidenceRepository evidence;
    @Autowired private EntityManager entityManager;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;

    private Long newIncidentId() {
        return incidents.createIncident("payment-demo", FailureType.DUPLICATE_PAYMENT,
                IncidentSeverity.CRITICAL).id();
    }

    private JsonNode reloadEvidence(Long id) throws Exception {
        entityManager.flush();
        entityManager.clear();
        var response = mvc.perform(get("/api/incidents/{id}/evidence", id))
                .andExpect(status().isOk())
                .andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    @Test
    void configSurvivesDatabaseReloadAndAppearsInEvidenceApi() throws Exception {
        Long id = newIncidentId();
        var config = new TournamentConfig(2000, 15, RESPONSE_LOST_AFTER_CHARGE, 42L);
        UUID run = UUID.randomUUID();
        evidence.save(id, run, METRICS, FAILURE, RECORDED_AT, config);

        JsonNode row = reloadEvidence(id).required(0);
        assertEquals(run.toString(), row.required("runId").asText());
        assertEquals(2000, row.required("expectedCharges").intValue());
        JsonNode saved = row.required("simulationConfig");
        assertEquals(2000, saved.required("orders").intValue());
        assertEquals(15, saved.required("failureRatePercent").intValue());
        assertEquals("RESPONSE_LOST_AFTER_CHARGE", saved.required("scenario").asText());
        assertEquals(42L, saved.required("seed").longValue());
    }

    @Test
    void legacyEvidenceStaysUnconfiguredWhenAnotherRunHasSeedZero() throws Exception {
        Long id = newIncidentId();
        var config = new TournamentConfig(2000, 15, RESPONSE_LOST_AFTER_CHARGE, 0L);
        evidence.save(id, UUID.randomUUID(), METRICS, FAILURE, RECORDED_AT);
        evidence.save(id, UUID.randomUUID(), METRICS, FAILURE, RECORDED_AT.plusSeconds(1), config);

        JsonNode rows = reloadEvidence(id);
        assertEquals(2, rows.size());
        assertFalse(rows.required(0).has("simulationConfig"));
        assertEquals(0L, rows.required(1).required("simulationConfig").required("seed").longValue());
        var snapshots = evidence.findByIncidentId(id);
        assertNull(snapshots.getFirst().simulationConfig());
        assertEquals(config, snapshots.getLast().simulationConfig());
    }

    @Test
    void rejectsMismatchedOrderCountBeforeSaving() {
        var config = new TournamentConfig(1000, 15, RESPONSE_LOST_AFTER_CHARGE, 42L);
        var incident = entityManager.getReference(IncidentEntity.class, newIncidentId());

        assertThrows(IllegalArgumentException.class, () -> new IncidentEvidenceEntity(
                incident, UUID.randomUUID(), METRICS, FAILURE, RECORDED_AT, config));
    }
}
