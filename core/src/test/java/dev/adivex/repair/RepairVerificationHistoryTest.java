package dev.adivex.repair;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.adivex.detection.DetectedFailure;
import dev.adivex.detection.PaymentMetrics;
import dev.adivex.detection.PaymentReplayClient;
import dev.adivex.incident.FailureType;
import dev.adivex.incident.IncidentEvidenceRepository;
import dev.adivex.incident.IncidentService;
import dev.adivex.incident.IncidentSeverity;
import dev.adivex.tournament.TournamentConfig;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.EmbeddedDatabaseConnection;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

import static dev.adivex.tournament.TournamentConfig.Scenario.RESPONSE_LOST_AFTER_CHARGE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
class RepairVerificationHistoryTest {

    private static final String VERIFY = "/api/incidents/{id}/runs/{run}/verify";
    private static final String HISTORY = "/api/incidents/{id}/repairs";
    private static final String DETAIL = HISTORY + "/{verificationId}";
    private static final TournamentConfig CONFIG =
            new TournamentConfig(2000, 15, RESPONSE_LOST_AFTER_CHARGE, 42L);
    private static final PaymentMetrics ORIGINAL =
            new PaymentMetrics("RETRY_ONCE", 2000, 2000, 2300, 300, 0);
    private static final PaymentMetrics PASS =
            new PaymentMetrics("IDEMPOTENT_RETRY", 2000, 2000, 2000, 0, 0);
    private static final DetectedFailure FAILURE = new DetectedFailure(
            FailureType.DUPLICATE_PAYMENT, IncidentSeverity.CRITICAL, "Duplicate charges", 300);

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private IncidentService incidents;
    @Autowired private IncidentEvidenceRepository evidence;
    @Autowired private EntityManager em;
    @MockitoBean private PaymentReplayClient client;

    private Long id;
    private final UUID run = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        id = incidents.createIncident("payment-demo", FailureType.DUPLICATE_PAYMENT,
                IncidentSeverity.CRITICAL).id();
        evidence.save(id, run, ORIGINAL, FAILURE, Instant.now(), CONFIG);
        reload();
    }

    private void reload() {
        em.flush();
        em.clear();
    }

    private JsonNode verifyRun(PaymentMetrics retry, PaymentMetrics candidate) throws Exception {
        when(client.fetchSimulation("BASELINE", CONFIG))
                .thenReturn(new PaymentMetrics("BASELINE", 2000, 1700, 2000, 0, 0));
        when(client.fetchSimulation("RETRY_ONCE", CONFIG)).thenReturn(retry);
        when(client.fetchSimulation("IDEMPOTENT_RETRY", CONFIG)).thenReturn(candidate);
        var result = mvc.perform(post(VERIFY, id, run)).andExpect(status().isOk()).andReturn();
        reload();
        return json.readTree(result.getResponse().getContentAsByteArray());
    }

    private JsonNode list(Long incidentId, int page, int size) throws Exception {
        var result = mvc.perform(get(HISTORY, incidentId)
                        .param("page", Integer.toString(page))
                        .param("size", Integer.toString(size)))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray());
    }

    @Test
    void storedReportMatchesPostResponseAfterReloadWithoutRerunningTournament() throws Exception {
        JsonNode saved = verifyRun(ORIGINAL, PASS);
        long verificationId = saved.required("verificationId").longValue();
        assertTrue(verificationId > 0);
        Instant.parse(saved.required("verifiedAt").asText());
        assertEquals("VERIFIED_FIX", saved.required("outcome").asText());
        assertEquals(run.toString(), saved.required("runId").asText());
        assertEquals(300, saved.required("before").required("duplicates").intValue());
        assertEquals(0, saved.required("after").required("duplicates").intValue());

        clearInvocations(client);
        JsonNode page = list(id, 0, 20);
        assertEquals(1, page.size());
        assertEquals(saved, page.required(0));
        var result = mvc.perform(get(DETAIL, id, verificationId))
                .andExpect(status().isOk()).andReturn();
        assertEquals(saved, json.readTree(result.getResponse().getContentAsByteArray()));
        verifyNoInteractions(client);
    }

    @Test
    void repeatedVerificationHasItsOwnIdAndNewestFirstHistory() throws Exception {
        JsonNode first = verifyRun(ORIGINAL, PASS);
        JsonNode second = verifyRun(ORIGINAL, PASS);
        assertNotEquals(first.required("verificationId"), second.required("verificationId"));
        assertEquals(second, list(id, 0, 1).required(0));
        assertEquals(first, list(id, 1, 1).required(0));
        assertEquals(0, list(id, 2, 1).size());
        assertEquals(1, evidence.findByIncidentId(id).size());
    }

    @Test
    void changedReplayIsRecordedWithoutARecommendation() throws Exception {
        var different = new PaymentMetrics("RETRY_ONCE", 2000, 2000, 2299, 299, 0);
        var saved = verifyRun(different, PASS);
        var row = list(id, 0, 20).required(0);
        assertEquals(saved, row);
        assertEquals("FAILURE_NOT_REPRODUCED", row.required("outcome").asText());
        assertFalse(row.required("failureReproduced").asBoolean());
        assertFalse(row.hasNonNull("after"));
        assertFalse(row.hasNonNull("recommendedStrategy"));
    }

    @Test
    void failedStrategiesStillProduceAHistoryEntry() throws Exception {
        var failed = new PaymentMetrics("IDEMPOTENT_RETRY", 2000, 1999, 2000, 0, 0);
        var saved = verifyRun(ORIGINAL, failed);
        var row = list(id, 0, 20).required(0);
        assertEquals(saved, row);
        assertEquals("NO_VERIFIED_FIX", row.required("outcome").asText());
        assertTrue(row.required("failureReproduced").asBoolean());
        assertFalse(row.hasNonNull("recommendedStrategy"));
    }

    @Test
    void isolatesIncidentsAndHandlesInvalidHistoryRequests() throws Exception {
        long verificationId = verifyRun(ORIGINAL, PASS).required("verificationId").longValue();
        Long other = incidents.createIncident("other-service", FailureType.DUPLICATE_PAYMENT,
                IncidentSeverity.CRITICAL).id();
        assertEquals(0, list(other, 0, 20).size());
        mvc.perform(get(DETAIL, other, verificationId)).andExpect(status().isNotFound());
        mvc.perform(get(HISTORY, Long.MAX_VALUE)).andExpect(status().isNotFound());
        mvc.perform(get(HISTORY, id).param("size", "101")).andExpect(status().isBadRequest());
        mvc.perform(get(HISTORY, id).param("page", "-1")).andExpect(status().isBadRequest());
    }

    @Test
    void unavailableSimulationAndUnknownRunDoNotSaveReports() throws Exception {
        mvc.perform(post(VERIFY, id, UUID.randomUUID())).andExpect(status().isNotFound());
        verifyNoInteractions(client);
        when(client.fetchSimulation(anyString(), eq(CONFIG)))
                .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Offline"));
        mvc.perform(post(VERIFY, id, run)).andExpect(status().isServiceUnavailable());
        reload();
        assertEquals(0, list(id, 0, 20).size());
    }
}
