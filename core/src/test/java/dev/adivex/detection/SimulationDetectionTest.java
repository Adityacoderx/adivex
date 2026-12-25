package dev.adivex.detection;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.adivex.incident.IncidentService;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static dev.adivex.tournament.TournamentConfig.Scenario.REQUEST_LOST_BEFORE_CHARGE;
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
class SimulationDetectionTest {

    private static final String URL = "/api/detection/payments/simulation/{strategy}";
    private static final TournamentConfig CONFIG =
            new TournamentConfig(2000, 15, RESPONSE_LOST_AFTER_CHARGE, 42L);
    private static final PaymentMetrics RETRY =
            new PaymentMetrics("RETRY_ONCE", 2000, 2000, 2300, 300, 0);

    @MockitoBean private PaymentReplayClient client;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private EntityManager entityManager;
    @Autowired private IncidentService incidents;

    private MockHttpServletRequestBuilder request(String strategy, TournamentConfig config) {
        return post(URL, strategy)
                .param("orders", Integer.toString(config.orders()))
                .param("failureRatePercent", Integer.toString(config.failureRatePercent()))
                .param("scenario", config.scenario().name())
                .param("seed", Long.toString(config.seed()));
    }

    private JsonNode simulate(String strategy, TournamentConfig config) throws Exception {
        var response = mvc.perform(request(strategy, config))
                .andExpect(status().isOk())
                .andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private JsonNode evidence(long id) throws Exception {
        entityManager.flush();
        entityManager.clear();
        var response = mvc.perform(get("/api/incidents/{id}/evidence", id))
                .andExpect(status().isOk())
                .andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    @Test
    void returnsTheRunIdAndConfigSavedWithTheEvidence() throws Exception {
        when(client.fetchSimulation("RETRY_ONCE", CONFIG)).thenReturn(RETRY);
        JsonNode result = simulate("RETRY_ONCE", CONFIG);
        String runId = result.required("runId").asText();
        UUID.fromString(runId);
        assertEquals(300, result.required("metrics").required("duplicates").intValue());
        assertEquals(1, result.required("incidents").size());
        JsonNode incident = result.required("incidents").required(0);
        assertEquals("DUPLICATE_PAYMENT", incident.required("failureType").asText());

        JsonNode rows = evidence(incident.required("id").longValue());
        assertEquals(1, rows.size());
        JsonNode saved = rows.required(0);
        assertEquals(runId, saved.required("runId").asText());
        assertEquals(300, saved.required("affectedCount").intValue());
        assertEquals(result.required("simulationConfig"), saved.required("simulationConfig"));
        assertEquals(CONFIG, json.treeToValue(saved.required("simulationConfig"), TournamentConfig.class));
        verify(client).fetchSimulation("RETRY_ONCE", CONFIG);
    }

    @Test
    void repeatedSimulationReusesTheIncidentButKeepsBothRuns() throws Exception {
        when(client.fetchSimulation("RETRY_ONCE", CONFIG)).thenReturn(RETRY);
        JsonNode first = simulate("RETRY_ONCE", CONFIG);
        JsonNode second = simulate("RETRY_ONCE", CONFIG);
        long id = first.required("incidents").required(0).required("id").longValue();
        assertEquals(id, second.required("incidents").required(0).required("id").longValue());
        assertNotEquals(first.required("runId"), second.required("runId"));
        JsonNode rows = evidence(id);
        assertEquals(2, rows.size());
        for (JsonNode result : new JsonNode[]{first, second}) {
            assertTrue(rows.findValues("runId").contains(result.required("runId")));
        }
    }

    @Test
    void failuresFromOneSimulationShareTheSameRunId() throws Exception {
        var config = new TournamentConfig(1000, 20, REQUEST_LOST_BEFORE_CHARGE, 0L);
        when(client.fetchSimulation("BASELINE", config))
                .thenReturn(new PaymentMetrics("BASELINE", 1000, 800, 800, 0, 200));

        JsonNode result = simulate("BASELINE", config);
        assertEquals(2, result.required("incidents").size());
        for (JsonNode incident : result.required("incidents")) {
            JsonNode row = evidence(incident.required("id").longValue()).required(0);
            assertEquals(result.required("runId"), row.required("runId"));
            assertEquals(config, json.treeToValue(row.required("simulationConfig"), TournamentConfig.class));
        }
    }

    @Test
    void healthySimulationReturnsMetricsWithoutCreatingAnIncident() throws Exception {
        int before = incidents.getAllIncidents().size();
        when(client.fetchSimulation("IDEMPOTENT_RETRY", CONFIG))
                .thenReturn(new PaymentMetrics("IDEMPOTENT_RETRY", 2000, 2000, 2000, 0, 0));

        JsonNode result = simulate("IDEMPOTENT_RETRY", CONFIG);
        assertEquals(0, result.required("incidents").size());
        assertEquals(2000, result.required("metrics").required("charges").intValue());
        assertEquals(before, incidents.getAllIncidents().size());
    }

    @Test
    void missingSeedOrInvalidRateRejectsRequestBeforeCallingSimulator() throws Exception {
        mvc.perform(post(URL, "RETRY_ONCE")
                        .param("orders", "2000")
                        .param("failureRatePercent", "15")
                        .param("scenario", "RESPONSE_LOST_AFTER_CHARGE"))
                .andExpect(status().isBadRequest());

        mvc.perform(post(URL, "RETRY_ONCE")
                        .param("orders", "2000")
                        .param("failureRatePercent", "101")
                        .param("scenario", "RESPONSE_LOST_AFTER_CHARGE")
                        .param("seed", "42"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(client);
    }
}
