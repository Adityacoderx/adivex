package dev.adivex;

import dev.adivex.detection.PaymentMetrics;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CoreTest {

    @Test
    void rejectDuplicateEvenWhenTotalsMatch() {

        assertFalse(TournamentController.passes(
                new PaymentMetrics(
                        "TEST", 100, 100, 100, 1, 1)));
    }

    @Test
    void rejectLostResponse() {

        assertFalse(TournamentController.passes(
                new PaymentMetrics(
                        "TEST", 100, 80, 100, 0, 0)));
    }

    @Test
    void acceptCompleteRun() {

        assertTrue(TournamentController.passes(
                new PaymentMetrics(
                        "TEST", 100, 100, 100, 0, 0)));
    }
}