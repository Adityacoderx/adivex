package dev.adivex.investigation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.adivex.detection.PaymentMetrics;
import dev.adivex.detection.PaymentReplayClient;
import dev.adivex.tournament.TournamentConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.EmbeddedDatabaseConnection;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static dev.adivex.tournament.TournamentConfig.Scenario.REQUEST_LOST_BEFORE_CHARGE;
import static dev.adivex.tournament.TournamentConfig.Scenario.RESPONSE_LOST_AFTER_CHARGE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.datasource.password=",
        "spring.datasource.generate-unique-name=true"
})
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.ANY,
        connection = EmbeddedDatabaseConnection.H2)
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class InvestigationApiTest {

    private static final String URL = "/api/investigations/payments/{strategy}";
    private static final TournamentConfig CONFIG =
            new TournamentConfig(2000, 15, RESPONSE_LOST_AFTER_CHARGE, 42L);
    private static final PaymentMetrics RETRY =
            new PaymentMetrics("RETRY_ONCE", 2000, 2000, 2300, 300, 0);
    private static final PaymentMetrics SAFE =
            new PaymentMetrics("IDEMPOTENT_RETRY", 2000, 2000, 2000, 0, 0);

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @MockitoBean private PaymentReplayClient client;

    private void stubDuplicateScenario() {
        when(client.fetchSimulation("RETRY_ONCE", CONFIG)).thenReturn(RETRY);
        when(client.fetchSimulation("BASELINE", CONFIG))
                .thenReturn(new PaymentMetrics("BASELINE", 2000, 1700, 2000, 0, 0));
        when(client.fetchSimulation("IDEMPOTENT_RETRY", CONFIG)).thenReturn(SAFE);
    }

    private MockHttpServletRequestBuilder request(String strategy, TournamentConfig config) {
        return post(URL, strategy)
                .param("orders", Integer.toString(config.orders()))
                .param("failureRatePercent", Integer.toString(config.failureRatePercent()))
                .param("scenario", config.scenario().name())
                .param("seed", Long.toString(config.seed()));
    }

    private JsonNode run(String strategy, TournamentConfig config) throws Exception {
        var response = mvc.perform(request(strategy, config))
                .andExpect(status().isOk()).andReturn().getResponse();
        var body = json.readTree(response.getContentAsByteArray());
        UUID.fromString(body.required("runId").asText());
        assertEquals(config, json.treeToValue(body.required("simulationConfig"), TournamentConfig.class));
        return body;
    }

    @Test
    void returnsTheCombinedReportAndAReadableVerification() throws Exception {
        stubDuplicateScenario();
        var result = run("RETRY_ONCE", CONFIG);
        assertEquals(300, result.required("metrics").required("duplicates").intValue());
        assertEquals(3, result.required("tournament").required("evaluations").size());
        assertEquals(1, result.required("incidents").size());
        var item = result.required("incidents").required(0);
        var incident = item.required("incident");
        var analysis = item.required("analysis");
        var proof = item.required("verification");

        assertEquals("DUPLICATE_PAYMENT", incident.required("failureType").asText());
        assertEquals(incident.required("id"), analysis.required("incidentId"));
        assertEquals(1, analysis.required("evidenceCount").intValue());
        assertEquals("HYPOTHESES_AVAILABLE", analysis.required("analysisStatus").asText());
        assertEquals(result.required("runId"), proof.required("runId"));
        assertEquals(incident.required("id"), proof.required("incidentId"));
        assertEquals(result.required("metrics"), proof.required("before"));
        assertEquals(proof.required("before"), proof.required("replayed"));
        assertEquals("VERIFIED_FIX", proof.required("outcome").asText());
        assertEquals("IDEMPOTENT_RETRY", proof.required("recommendedStrategy").asText());
        assertEquals(0, proof.required("after").required("duplicates").intValue());

        var stored = mvc.perform(get("/api/incidents/{id}/repairs/{verificationId}",
                        incident.required("id").longValue(), proof.required("verificationId").longValue()))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertEquals(proof, json.readTree(stored.getContentAsByteArray()));
    }

    @Test
    void healthyRunReturnsNoIncidentsAndSkipsTournament() throws Exception {
        when(client.fetchSimulation("IDEMPOTENT_RETRY", CONFIG)).thenReturn(SAFE);
        var result = run("IDEMPOTENT_RETRY", CONFIG);
        assertTrue(result.required("incidents").isArray());
        assertEquals(0, result.required("incidents").size());
        assertFalse(result.hasNonNull("tournament"));
        verify(client, only()).fetchSimulation("IDEMPOTENT_RETRY", CONFIG);
    }

    @Test
    void twoIncidentsShareOneTournamentAndOneRun() throws Exception {
        var config = new TournamentConfig(1000, 20, REQUEST_LOST_BEFORE_CHARGE, 0L);
        when(client.fetchSimulation("BASELINE", config))
                .thenReturn(new PaymentMetrics("BASELINE", 1000, 800, 800, 0, 200));
        when(client.fetchSimulation("RETRY_ONCE", config))
                .thenReturn(new PaymentMetrics("RETRY_ONCE", 1000, 1000, 1000, 0, 0));
        when(client.fetchSimulation("IDEMPOTENT_RETRY", config))
                .thenReturn(new PaymentMetrics("IDEMPOTENT_RETRY", 1000, 1000, 1000, 0, 0));

        var result = run("BASELINE", config);
        assertEquals(2, result.required("incidents").size());
        var failures = new HashSet<String>();
        var verificationIds = new HashSet<Long>();
        for (var item : result.required("incidents")) {
            var incident = item.required("incident");
            var proof = item.required("verification");
            failures.add(incident.required("failureType").asText());
            assertEquals(result.required("runId"), proof.required("runId"));
            assertEquals(incident.required("id"), proof.required("incidentId"));
            verificationIds.add(proof.required("verificationId").longValue());
        }
        assertEquals(Set.of("MISSING_PAYMENT", "PAYMENT_TIMEOUT"), failures);
        assertEquals(2, verificationIds.size());
        verify(client, times(2)).fetchSimulation("BASELINE", config);
        verify(client).fetchSimulation("RETRY_ONCE", config);
        verify(client).fetchSimulation("IDEMPOTENT_RETRY", config);
        verifyNoMoreInteractions(client);
    }

    @Test
    void repeatedRequestReusesActiveIncidentButKeepsEvidenceSeparate() throws Exception {
        stubDuplicateScenario();
        var first = run("RETRY_ONCE", CONFIG);
        var next = run("RETRY_ONCE", CONFIG);
        var a = first.at("/incidents/0/verification");
        var b = next.at("/incidents/0/verification");
        assertEquals(a.required("incidentId"), b.required("incidentId"));
        assertNotEquals(a.required("runId"), b.required("runId"));
        assertNotEquals(a.required("evidenceId"), b.required("evidenceId"));
        assertNotEquals(a.required("verificationId"), b.required("verificationId"));
        var analysis = next.at("/incidents/0/analysis");
        assertEquals(1, analysis.required("evidenceCount").intValue());
        assertTrue(analysis.required("hypotheses").size() > 0);
        for (var hypothesis : analysis.required("hypotheses")) {
            var ids = hypothesis.required("evidenceIds");
            assertEquals(1, ids.size());
            assertEquals(b.required("evidenceId"), ids.required(0));
        }
    }

    @Test
    void replayMismatchDoesNotClaimTheIncidentWasFixed() throws Exception {
        stubDuplicateScenario();
        when(client.fetchSimulation("RETRY_ONCE", CONFIG)).thenReturn(RETRY,
                new PaymentMetrics("RETRY_ONCE", 2000, 2000, 2200, 200, 0));
        var proof = run("RETRY_ONCE", CONFIG).at("/incidents/0/verification");
        assertEquals("FAILURE_NOT_REPRODUCED", proof.required("outcome").asText());
        assertFalse(proof.required("failureReproduced").booleanValue());
        assertFalse(proof.hasNonNull("after"));
        assertFalse(proof.hasNonNull("recommendedStrategy"));
    }

    @Test
    void rejectsBadInputBeforeContactingTheSimulator() throws Exception {
        mvc.perform(request("UNKNOWN", CONFIG)).andExpect(status().isBadRequest());
        mvc.perform(post(URL, "BASELINE").param("orders", "2000")
                        .param("failureRatePercent", "15")
                        .param("scenario", "RESPONSE_LOST_AFTER_CHARGE"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(URL, "BASELINE").param("orders", "2000")
                        .param("failureRatePercent", "101").param("seed", "42")
                        .param("scenario", "RESPONSE_LOST_AFTER_CHARGE"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(URL, "BASELINE").param("orders", "2000")
                        .param("failureRatePercent", "15").param("seed", "42")
                        .param("scenario", "NONE"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(client);
    }

    @Test
    void getDoesNotStartAnInvestigation() throws Exception {
        mvc.perform(get(URL, "BASELINE")).andExpect(status().isMethodNotAllowed());
        verifyNoInteractions(client);
    }

    @Test
    void preservesSimulatorTimeoutStatus() throws Exception {
        when(client.fetchSimulation("RETRY_ONCE", CONFIG)).thenThrow(
                new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Replay service unavailable"));
        mvc.perform(request("RETRY_ONCE", CONFIG)).andExpect(status().isGatewayTimeout());
        verify(client, only()).fetchSimulation("RETRY_ONCE", CONFIG);
    }
}
