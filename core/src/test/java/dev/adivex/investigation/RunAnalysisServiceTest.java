package dev.adivex.investigation;

import dev.adivex.detection.DetectionService;
import dev.adivex.detection.PaymentMetrics;
import dev.adivex.detection.PaymentReplayClient;
import dev.adivex.detection.SimulationDetectionResult;
import dev.adivex.incident.IncidentEvidenceRepository;
import dev.adivex.tournament.TournamentConfig;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.EmbeddedDatabaseConnection;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static dev.adivex.tournament.TournamentConfig.Scenario.RESPONSE_LOST_AFTER_CHARGE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.datasource.password="
})
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.ANY,
        connection = EmbeddedDatabaseConnection.H2)
@Transactional
class RunAnalysisServiceTest {

    @Autowired
    private RunAnalysisService analysisService;

    @Autowired
    private DetectionService detectionService;

    @Autowired
    private IncidentEvidenceRepository evidenceRepository;

    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private PaymentReplayClient client;

    private SimulationDetectionResult simulate(int duplicates) {

        var config = new TournamentConfig(
                100,
                duplicates,
                RESPONSE_LOST_AFTER_CHARGE,
                42L);

        var metrics = new PaymentMetrics(
                "RETRY_ONCE",
                100,
                100,
                100 + duplicates,
                duplicates,
                0);

        when(client.fetchSimulation("RETRY_ONCE", config))
                .thenReturn(metrics);

        return detectionService.detectFromSimulation(
                "RETRY_ONCE", config);
    }

    @Test
    void analyzesOnlyEvidenceFromRequestedRun() {

        var first = simulate(20);
        var second = simulate(5);

        var incident = first.incidents().getFirst();

        assertEquals(
                incident.id(),
                second.incidents().getFirst().id());

        assertNotEquals(first.runId(), second.runId());

        entityManager.flush();
        entityManager.clear();

        var evidence = evidenceRepository
                .findByIncidentId(incident.id());

        assertEquals(2, evidence.size());

        for (var run : List.of(first, second)) {

            var expected = evidence.stream()
                    .filter(e -> e.runId().equals(run.runId()))
                    .findFirst()
                    .orElseThrow();

            var report = analysisService.analyze(
                    incident, run.runId());

            assertEquals(1, report.evidenceCount());

            assertFalse(report.hypotheses().isEmpty());

            for (var hypothesis : report.hypotheses()) {

                assertEquals(
                        List.of(expected.id()),
                        hypothesis.evidenceIds());
            }
        }
    }

    @Test
    void rejectsUnknownRunId() {

        var result = simulate(20);

        var incident = result.incidents().getFirst();

        assertThrows(
                IllegalStateException.class,
                () -> analysisService.analyze(
                        incident, UUID.randomUUID()));
    }
}