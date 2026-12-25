package dev.adivex.repair;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.adivex.detection.DetectedFailure;
import dev.adivex.detection.PaymentMetrics;
import dev.adivex.detection.PaymentReplayClient;
import dev.adivex.incident.FailureType;
import dev.adivex.incident.IncidentEvidenceRepository;
import dev.adivex.incident.IncidentService;
import dev.adivex.incident.IncidentSeverity;
import dev.adivex.incident.IncidentStatus;
import dev.adivex.tournament.TournamentConfig;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.EmbeddedDatabaseConnection;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

import static dev.adivex.tournament.TournamentConfig.Scenario.RESPONSE_LOST_AFTER_CHARGE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
class RepairVerificationApiTest {

    private static final String URL = "/api/incidents/{incidentId}/runs/{runId}/verify";
    private static final TournamentConfig CONFIG =
            new TournamentConfig(2000, 15, RESPONSE_LOST_AFTER_CHARGE, 42L);
    private static final PaymentMetrics RETRY =
            new PaymentMetrics("RETRY_ONCE", 2000, 2000, 2300, 300, 0);
    private static final DetectedFailure FAILURE = new DetectedFailure(
            FailureType.DUPLICATE_PAYMENT, IncidentSeverity.CRITICAL, "Duplicate charges", 300);

    @MockitoBean private PaymentReplayClient client;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private IncidentService incidents;
    @Autowired private IncidentEvidenceRepository evidence;
    @Autowired private EntityManager entityManager;

    private Long create(String service) {
        return incidents.createIncident(service, FailureType.DUPLICATE_PAYMENT,
                IncidentSeverity.CRITICAL).id();
    }

    private void reload() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void replaysTheRequestedRunEvenIfAnotherObservationIsNewer() throws Exception {
        Long id = create("payment-demo");
        UUID run = UUID.randomUUID();
        Instant at = Instant.parse("2026-12-25T10:00:00Z");
        evidence.save(id, run, RETRY, FAILURE, at, CONFIG);
        evidence.save(id, UUID.randomUUID(), RETRY, FAILURE, at.plusSeconds(1),
                new TournamentConfig(2000, 15, RESPONSE_LOST_AFTER_CHARGE, 99L));
        reload();

        when(client.fetchSimulation("BASELINE", CONFIG))
                .thenReturn(new PaymentMetrics("BASELINE", 2000, 1700, 2000, 0, 0));
        when(client.fetchSimulation("RETRY_ONCE", CONFIG)).thenReturn(RETRY);
        when(client.fetchSimulation("IDEMPOTENT_RETRY", CONFIG))
                .thenReturn(new PaymentMetrics("IDEMPOTENT_RETRY", 2000, 2000, 2000, 0, 0));

        var response = mvc.perform(post(URL, id, run)).andExpect(status().isOk())
                .andReturn().getResponse();
        var body = json.readTree(response.getContentAsByteArray());
        assertEquals(run.toString(), body.required("runId").asText());
        assertEquals(42L, body.required("simulationConfig").required("seed").longValue());
        assertEquals("VERIFIED_FIX", body.required("outcome").asText());
        assertEquals("IDEMPOTENT_RETRY", body.required("recommendedStrategy").asText());
        assertEquals(300, body.required("before").required("duplicates").intValue());
        assertEquals(0, body.required("after").required("duplicates").intValue());
        assertTrue(body.required("failureReproduced").booleanValue());
        verify(client).fetchSimulation("BASELINE", CONFIG);
        verify(client).fetchSimulation("RETRY_ONCE", CONFIG);
        verify(client).fetchSimulation("IDEMPOTENT_RETRY", CONFIG);
        reload();
        assertEquals(2, evidence.findByIncidentId(id).size());
        assertEquals(IncidentStatus.OPEN, incidents.getIncidentById(id).orElseThrow().status());
    }

    @Test
    void aValidRunOnAnotherIncidentIsNotAValidPair() throws Exception {
        Long id = create("payment-demo");
        UUID run = UUID.randomUUID();
        evidence.save(id, run, RETRY, FAILURE, Instant.now(), CONFIG);
        Long otherId = create("other-service");
        reload();
        mvc.perform(post(URL, otherId, run)).andExpect(status().isNotFound());
        verifyNoInteractions(client);
    }

    @Test
    void rejectsLegacyEvidenceWithoutInventingASeed() throws Exception {
        Long id = create("payment-demo");
        UUID run = UUID.randomUUID();
        evidence.save(id, run, RETRY, FAILURE, Instant.now());
        reload();
        mvc.perform(post(URL, id, run)).andExpect(status().isConflict());
        verifyNoInteractions(client);
    }

    @Test
    void malformedRunIdIsRejectedBeforeSimulation() throws Exception {
        mvc.perform(post(URL, 1L, "not-a-uuid")).andExpect(status().isBadRequest());
        verifyNoInteractions(client);
    }
}
