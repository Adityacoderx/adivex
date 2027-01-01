package dev.adivex.investigation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.adivex.detection.DetectedFailure;
import dev.adivex.detection.PaymentMetrics;
import dev.adivex.detection.PaymentReplayClient;
import dev.adivex.incident.FailureType;
import dev.adivex.incident.IncidentEvidence;
import dev.adivex.incident.IncidentEvidenceRepository;
import dev.adivex.incident.IncidentService;
import dev.adivex.incident.IncidentSeverity;
import dev.adivex.repair.RepairVerificationHistory;
import dev.adivex.repair.RepairVerificationReport;
import dev.adivex.tournament.TournamentConfig;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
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

import static dev.adivex.repair.RepairVerificationReport.Outcome.*;
import static dev.adivex.tournament.TournamentConfig.Scenario.RESPONSE_LOST_AFTER_CHARGE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.datasource.password="
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY,
        connection = EmbeddedDatabaseConnection.H2)
@AutoConfigureMockMvc
@Transactional
class RunContextApiTest {

    private static final String PATH = "/api/incidents/{id}/runs/{run}/context";
    private static final TournamentConfig CONFIG = new TournamentConfig(
            2000, 15, RESPONSE_LOST_AFTER_CHARGE, 42L);
    private static final PaymentMetrics ORIGINAL =
            new PaymentMetrics("RETRY_ONCE", 2000, 2000, 2300, 300, 0);
    private static final PaymentMetrics REPAIRED =
            new PaymentMetrics("IDEMPOTENT_RETRY", 2000, 2000, 2000, 0, 0);

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired IncidentService incidents;
    @Autowired IncidentEvidenceRepository evidence;
    @Autowired RepairVerificationHistory repairs;
    @Autowired EntityManager em;
    @MockitoBean PaymentReplayClient simulator;

    private Long id;
    private IncidentEvidence first;

    @BeforeEach
    void setUp() {
        id = incidents.createIncident("payment-demo", FailureType.DUPLICATE_PAYMENT,
                IncidentSeverity.CRITICAL).id();
        first = recordObservation(UUID.randomUUID(), CONFIG);
    }

    private IncidentEvidence recordObservation(UUID run, TournamentConfig config) {
        var failure = new DetectedFailure(FailureType.DUPLICATE_PAYMENT,
                IncidentSeverity.CRITICAL, "Duplicate payments", 300);
        evidence.save(id, run, ORIGINAL, failure, Instant.now(), config);
        return evidence.findByIncidentIdAndRunId(id, run).orElseThrow();
    }

    private Long saveReport(IncidentEvidence row, UUID reportedRun, boolean verified) {
        return repairs.append(new RepairVerificationReport(
                id, reportedRun, row.id(), CONFIG, ORIGINAL, ORIGINAL, verified ? REPAIRED : null,
                verified ? VERIFIED_FIX : NO_VERIFIED_FIX, "Simulation result")).verificationId();
    }

    private JsonNode context(UUID run) throws Exception {
        em.flush();
        em.clear();
        var response = mvc.perform(get(PATH, id, run)).andExpect(status().isOk()).andReturn();
        return json.readTree(response.getResponse().getContentAsByteArray());
    }

    @Test
    void missingReportIsExplicitAndEverySourcePointerResolves() throws Exception {
        var result = context(first.runId());
        assertEquals("NO_REPORT", result.at("/verificationOutcome").asText());
        assertTrue(result.at("/latestVerification").isNull());
        assertEquals(300, result.at("/evidence/duplicates").intValue());
        assertEquals(2, result.required("sources").size());
        for (var source : result.required("sources")) {
            assertEquals(source.required("id"), result.at(source.required("pointer").asText()).required("id"));
        }
    }

    @Test
    void anotherRunCannotProvideTheEvidenceOrVerification() throws Exception {
        var other = recordObservation(UUID.randomUUID(), CONFIG);
        saveReport(other, other.runId(), true);
        var result = context(first.runId());
        assertEquals(first.runId().toString(), result.at("/evidence/runId").asText());
        assertEquals(1, result.at("/analysis/evidenceCount").asInt());
        assertFalse(result.at("/analysis/hypotheses").isEmpty());
        for (var hypothesis : result.at("/analysis/hypotheses")) {
            assertEquals(1, hypothesis.required("evidenceIds").size());
            assertEquals(first.id().longValue(), hypothesis.at("/evidenceIds/0").longValue());
        }
        assertEquals("NO_REPORT", result.at("/verificationOutcome").asText());
        assertFalse(result.toString().contains(other.runId().toString()));
    }

    @Test
    void exposesSimulationProofWithItsSourceAndKeepsIncidentOpen() throws Exception {
        long verification = saveReport(first, first.runId(), true);
        var result = context(first.runId());
        assertEquals("VERIFIED_FIX", result.at("/verificationOutcome").asText());
        assertEquals("OPEN", result.at("/incident/status").asText());
        assertEquals(verification, result.at("/latestVerification/verificationId").longValue());
        assertEquals(0, result.at("/latestVerification/after/duplicates").intValue());
        assertEquals(verification, result.at("/sources/2/id").longValue());
        assertEquals("/latestVerification", result.at("/sources/2/pointer").asText());
    }

    @Test
    void latestAttemptWinsEvenWhenASuccessIsOlderAndTimestampsTie() throws Exception {
        saveReport(first, first.runId(), true);
        long last = saveReport(first, first.runId(), false);
        em.flush();
        em.createNativeQuery("UPDATE repair_verifications SET verified_at = :time WHERE evidence_id = :id")
                .setParameter("time", Instant.parse("2026-01-01T00:00:00Z"))
                .setParameter("id", first.id()).executeUpdate();
        var result = context(first.runId());
        assertEquals("NO_VERIFIED_FIX", result.at("/verificationOutcome").asText());
        assertEquals(last, result.at("/latestVerification/verificationId").longValue());
    }

    @Test
    void allowsOlderEvidenceWithoutInventingASimulation() throws Exception {
        var manual = recordObservation(UUID.randomUUID(), null);
        var result = context(manual.runId());
        assertTrue(result.at("/evidence/simulationConfig").isMissingNode());
        assertEquals("NO_REPORT", result.at("/verificationOutcome").asText());
    }

    @Test
    void unknownAndCrossIncidentLookupsGiveTheSameNotFoundResponse() throws Exception {
        var other = incidents.createIncident("other", FailureType.DUPLICATE_PAYMENT,
                IncidentSeverity.HIGH).id();
        mvc.perform(get(PATH, other, first.runId())).andExpect(status().isNotFound());
        mvc.perform(get(PATH, Long.MAX_VALUE, first.runId())).andExpect(status().isNotFound());
        mvc.perform(get(PATH, id, UUID.randomUUID())).andExpect(status().isNotFound());
    }

    @Test
    void rejectsConflictingReportIdentityWithoutReturningTheReport() throws Exception {
        UUID mismatch = UUID.randomUUID();
        saveReport(first, mismatch, true);
        em.flush();
        em.clear();
        var result = mvc.perform(get(PATH, id, first.runId())).andExpect(status().isConflict()).andReturn();
        assertFalse(result.getResponse().getContentAsString().contains(mismatch.toString()));
    }

    @Test
    void readingTwiceDoesNotVerifyReplayOrWrite() throws Exception {
        var before = context(first.runId());
        assertEquals(before, context(first.runId()));
        verifyNoInteractions(simulator);
        assertEquals(1, evidence.findByIncidentId(id).size());
        assertTrue(repairs.list(id, 0, 20).isEmpty());
    }

    @Test
    void rejectsMalformedRunIdsAndPostRequests() throws Exception {
        mvc.perform(get(PATH, id, "bad-uuid")).andExpect(status().isBadRequest());
        mvc.perform(post(PATH, id, first.runId())).andExpect(status().isMethodNotAllowed());
    }
}
