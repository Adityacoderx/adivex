package dev.adivex.investigation;

import dev.adivex.detection.PaymentMetrics;
import dev.adivex.detection.PaymentReplayClient;
import dev.adivex.incident.FailureType;
import dev.adivex.repair.RepairVerificationHistory;
import dev.adivex.repair.RepairVerificationReport;
import dev.adivex.repair.RepairVerificationService;
import dev.adivex.tournament.TournamentConfig;
import dev.adivex.tournament.TournamentReport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.EmbeddedDatabaseConnection;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static dev.adivex.tournament.TournamentConfig.Scenario.REQUEST_LOST_BEFORE_CHARGE;
import static dev.adivex.tournament.TournamentConfig.Scenario.RESPONSE_LOST_AFTER_CHARGE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.datasource.password="
})
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.ANY,
        connection = EmbeddedDatabaseConnection.H2)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class InvestigationServiceTest {

    // No test-level transaction. Check the real commit and rollback boundaries.
    private static final TournamentConfig CONFIG =
            new TournamentConfig(100, 20, REQUEST_LOST_BEFORE_CHARGE, 42L);
    private static final PaymentMetrics BASELINE =
            new PaymentMetrics("BASELINE", 100, 80, 80, 0, 20);
    private static final PaymentMetrics RETRY =
            new PaymentMetrics("RETRY_ONCE", 100, 100, 100, 0, 0);
    private static final PaymentMetrics SAFE =
            new PaymentMetrics("IDEMPOTENT_RETRY", 100, 100, 100, 0, 0);

    @Autowired private InvestigationService service;
    @Autowired private RepairVerificationHistory history;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private PaymentReplayClient client;
    @MockitoSpyBean private RepairVerificationService verification;

    private long reports() {
        return jdbc.queryForObject("select count(*) from repair_verifications", Long.class);
    }

    private long observations() {
        return jdbc.queryForObject("select count(*) from incident_evidence", Long.class);
    }

    private void simulateTwoFailures() {
        when(client.fetchSimulation(anyString(), eq(CONFIG))).thenAnswer(call -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                    "Simulator calls must run outside the report transaction");
            String strategy = call.getArgument(0);
            return switch (strategy) {
                case "BASELINE" -> BASELINE;
                case "RETRY_ONCE" -> RETRY;
                case "IDEMPOTENT_RETRY" -> SAFE;
                default -> throw new AssertionError("Unexpected strategy " + strategy);
            };
        });
    }

    @Test
    void healthyRunSkipsTournamentAndWritesNothing() {
        when(client.fetchSimulation("IDEMPOTENT_RETRY", CONFIG)).thenReturn(SAFE);
        long saved = reports();
        long evidence = observations();

        var result = service.investigate("IDEMPOTENT_RETRY", CONFIG);

        assertNotNull(result.runId());
        assertEquals(SAFE, result.metrics());
        assertTrue(result.incidents().isEmpty());
        assertNull(result.tournament());
        assertEquals(saved, reports());
        assertEquals(evidence, observations());
        verify(client, only()).fetchSimulation("IDEMPOTENT_RETRY", CONFIG);
    }

    @Test
    void twoIncidentsShareOneTournamentAndKeepTheirOwnEvidence() {
        simulateTwoFailures();
        long saved = reports();
        long evidence = observations();

        var result = service.investigate("BASELINE", CONFIG);

        assertEquals(CONFIG, result.simulationConfig());
        assertEquals(BASELINE, result.metrics());
        assertEquals(2, result.incidents().size());
        assertEquals(Set.of(FailureType.MISSING_PAYMENT, FailureType.PAYMENT_TIMEOUT),
                result.incidents().stream().map(r -> r.incident().failureType())
                        .collect(Collectors.toSet()));
        assertEquals(3, result.tournament().evaluations().size());
        assertEquals(saved + 2, reports());
        assertEquals(evidence + 2, observations());
        assertNotEquals(result.incidents().getFirst().verification().report().evidenceId(),
                result.incidents().getLast().verification().report().evidenceId());

        for (var item : result.incidents()) {
            Long id = item.incident().id();
            var stored = history.get(id, item.verification().verificationId()).report();
            assertEquals(result.runId(), stored.runId());
            assertEquals(id, stored.incidentId());
            assertEquals(id, item.analysis().incidentId());
            assertEquals(1, item.analysis().evidenceCount());
            assertEquals(RepairVerificationReport.Outcome.VERIFIED_FIX, stored.outcome());
            assertEquals(BASELINE, stored.before());
            verify(verification).verifyWithTournament(
                    eq(id), eq(result.runId()), same(result.tournament()));
        }

        // One initial simulation, followed by one replay per strategy.
        verify(client, times(2)).fetchSimulation("BASELINE", CONFIG);
        verify(client).fetchSimulation("RETRY_ONCE", CONFIG);
        verify(client).fetchSimulation("IDEMPOTENT_RETRY", CONFIG);
        verifyNoMoreInteractions(client);
    }

    @Test
    void secondVerificationFailureRollsBackBothReportsButKeepsEvidence() {
        simulateTwoFailures();
        long saved = reports();
        long evidence = observations();
        var failure = new IllegalStateException("Second verification failed");
        doCallRealMethod().doThrow(failure).when(verification)
                .verifyWithTournament(anyLong(), any(UUID.class), any(TournamentReport.class));

        var thrown = assertThrows(IllegalStateException.class,
                () -> service.investigate("BASELINE", CONFIG));

        assertSame(failure, thrown);
        assertEquals(saved, reports());
        assertEquals(evidence + 2, observations());
    }

    @Test
    void duplicateChargesAreReproducedAndCorrectedInSimulation() {
        var config = new TournamentConfig(2000, 15, RESPONSE_LOST_AFTER_CHARGE, 42L);
        var original = new PaymentMetrics("RETRY_ONCE", 2000, 2000, 2300, 300, 0);
        var safe = new PaymentMetrics("IDEMPOTENT_RETRY", 2000, 2000, 2000, 0, 0);
        when(client.fetchSimulation("RETRY_ONCE", config)).thenReturn(original);
        when(client.fetchSimulation("BASELINE", config))
                .thenReturn(new PaymentMetrics("BASELINE", 2000, 1700, 2000, 0, 0));
        when(client.fetchSimulation("IDEMPOTENT_RETRY", config)).thenReturn(safe);

        var result = service.investigate("RETRY_ONCE", config);

        assertEquals(1, result.incidents().size());
        var item = result.incidents().getFirst();
        assertEquals(FailureType.DUPLICATE_PAYMENT, item.incident().failureType());
        var proof = item.verification().report();
        assertEquals(result.runId(), proof.runId());
        assertEquals(original, proof.before());
        assertEquals(original, proof.replayed());
        assertEquals(safe, proof.after());
        assertEquals(RepairVerificationReport.Outcome.VERIFIED_FIX, proof.outcome());
    }

    @Test
    void failedTournamentLeavesEvidenceWithoutPartialReports() {
        long saved = reports();
        long evidence = observations();
        var failure = new IllegalStateException("Simulator unavailable");
        // The initial detection succeeds, then the tournament cannot fetch a strategy.
        when(client.fetchSimulation("BASELINE", CONFIG)).thenReturn(BASELINE);
        when(client.fetchSimulation("RETRY_ONCE", CONFIG)).thenThrow(failure);
        when(client.fetchSimulation("IDEMPOTENT_RETRY", CONFIG)).thenReturn(SAFE);

        var thrown = assertThrows(IllegalStateException.class,
                () -> service.investigate("BASELINE", CONFIG));

        assertSame(failure, thrown);
        assertEquals(saved, reports());
        assertEquals(evidence + 2, observations());
        verify(verification, never()).verifyWithTournament(
                anyLong(), any(UUID.class), any(TournamentReport.class));
    }
}
