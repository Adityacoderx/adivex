package dev.adivex.rca;

import dev.adivex.detection.DetectionService;
import dev.adivex.detection.PaymentMetrics;
import dev.adivex.incident.FailureType;
import dev.adivex.incident.Incident;
import dev.adivex.incident.IncidentService;
import dev.adivex.incident.IncidentSeverity;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.EmbeddedDatabaseConnection;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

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
class RootCauseAnalysisTest {

    private static final String URL =
            "/api/incidents/{id}/analysis";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private DetectionService detectionService;

    @Autowired
    private IncidentService incidentService;

    @Test
    void shouldAnalyzeDuplicatePayment() throws Exception {

        PaymentMetrics metrics = new PaymentMetrics(
                "RETRY_ONCE", 100, 100, 120, 20, 0);

        Incident incident = detectionService
                .detectAndCreateIncidents(metrics)
                .getFirst();

        mvc.perform(get(URL, incident.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.failureType")
                        .value("DUPLICATE_PAYMENT"))
                .andExpect(jsonPath("$.analysisStatus")
                        .value("HYPOTHESES_AVAILABLE"))
                .andExpect(jsonPath("$.evidenceCount").value(1))
                .andExpect(jsonPath("$.hypotheses", hasSize(2)));
    }

    @Test
    void shouldAnalyzeMissingPayment() throws Exception {

        PaymentMetrics metrics = new PaymentMetrics(
                "MULTIPLE_FAILURES", 100, 80, 95, 0, 5);

        Incident incident = detectionService
                .detectAndCreateIncidents(metrics)
                .stream()
                .filter(i -> i.failureType()
                        == FailureType.MISSING_PAYMENT)
                .findFirst()
                .orElseThrow();

        mvc.perform(get(URL, incident.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.failureType")
                        .value("MISSING_PAYMENT"))
                .andExpect(jsonPath("$.analysisStatus")
                        .value("HYPOTHESES_AVAILABLE"))
                .andExpect(jsonPath("$.hypotheses", hasSize(2)));
    }

    @Test
    void shouldAnalyzePaymentTimeout() throws Exception {

        PaymentMetrics metrics = new PaymentMetrics(
                "BASELINE", 100, 80, 100, 0, 0);

        Incident incident = detectionService
                .detectAndCreateIncidents(metrics)
                .getFirst();

        mvc.perform(get(URL, incident.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.failureType")
                        .value("PAYMENT_TIMEOUT"))
                .andExpect(jsonPath("$.analysisStatus")
                        .value("HYPOTHESES_AVAILABLE"))
                .andExpect(jsonPath("$.hypotheses", hasSize(2)));
    }

    @Test
    void shouldReturnInsufficientEvidence() throws Exception {

        Incident incident = incidentService.createIncident(
                "manual-test",
                FailureType.PAYMENT_TIMEOUT,
                IncidentSeverity.HIGH);

        mvc.perform(get(URL, incident.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysisStatus")
                        .value("INSUFFICIENT_EVIDENCE"))
                .andExpect(jsonPath("$.evidenceCount").value(0))
                .andExpect(jsonPath("$.hypotheses", hasSize(0)));
    }

    @Test
    void shouldReturnUnsupportedFailureType() throws Exception {

        Incident incident = incidentService.createIncident(
                "cpu-test",
                FailureType.HIGH_CPU_USAGE,
                IncidentSeverity.HIGH);

        mvc.perform(get(URL, incident.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysisStatus")
                        .value("UNSUPPORTED_FAILURE_TYPE"))
                .andExpect(jsonPath("$.hypotheses", hasSize(0)));
    }

    @Test
    void shouldReturn404ForMissingIncident() throws Exception {

        mvc.perform(get(URL, Long.MAX_VALUE))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldAnalyzeMultipleFailuresIndependently()
            throws Exception {

        PaymentMetrics metrics = new PaymentMetrics(
                "MULTIPLE_FAILURES", 100, 80, 95, 0, 5);

        var incidents = detectionService
                .detectAndCreateIncidents(metrics);

        assertEquals(2, incidents.size());

        Incident timeout = incidents.stream()
                .filter(i -> i.failureType()
                        == FailureType.PAYMENT_TIMEOUT)
                .findFirst()
                .orElseThrow();

        Incident missing = incidents.stream()
                .filter(i -> i.failureType()
                        == FailureType.MISSING_PAYMENT)
                .findFirst()
                .orElseThrow();

        assertNotEquals(timeout.id(), missing.id());

        mvc.perform(get(URL, timeout.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hypotheses", hasSize(1)));

        mvc.perform(get(URL, missing.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hypotheses", hasSize(2)));
    }
}