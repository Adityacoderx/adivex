package dev.adivex;

import dev.adivex.detection.PaymentMetrics;
import dev.adivex.detection.PaymentReplayClient;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TournamentController {

    private final PaymentReplayClient demo;

    public TournamentController(PaymentReplayClient demo) {
        this.demo = demo;
    }

    record Report(
            List<PaymentMetrics> runs,
            String recommendation) {
    }

    static boolean passes(PaymentMetrics run) {

        return run.orders() == 100
                && run.acknowledged() == run.orders()
                && run.charges() == run.orders()
                && run.duplicates() == 0
                && run.missing() == 0;
    }

    @GetMapping("/tournament")
    public Report compare() {

        List<PaymentMetrics> runs = List.of(
                "BASELINE",
                "RETRY_ONCE",
                "IDEMPOTENT_RETRY"
        )
                .stream()
                .map(demo::fetchMetrics)
                .toList();

        String choice = runs.stream()
                .skip(1)
                .filter(TournamentController::passes)
                .map(PaymentMetrics::strategy)
                .findFirst()
                .orElse("NONE");

        return new Report(runs, choice);
    }
}