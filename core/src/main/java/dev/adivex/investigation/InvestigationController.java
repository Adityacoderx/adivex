package dev.adivex.investigation;

import dev.adivex.tournament.TournamentConfig;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/investigations")
public class InvestigationController {

    public enum Strategy {
        BASELINE,
        RETRY_ONCE,
        IDEMPOTENT_RETRY
    }

    private final InvestigationService investigations;

    public InvestigationController(InvestigationService investigations) {
        this.investigations = investigations;
    }

    // Each POST starts a new run, even when the caller repeats the same seed.
    @PostMapping("/payments/{strategy}")
    public InvestigationReport investigatePayment(
            @PathVariable("strategy") Strategy strategy,
            @RequestParam("orders") int orders,
            @RequestParam("failureRatePercent") int failureRatePercent,
            @RequestParam("scenario") TournamentConfig.Scenario scenario,
            @RequestParam("seed") long seed) {

        var config = new TournamentConfig(orders, failureRatePercent, scenario, seed);
        return investigations.investigate(strategy.name(), config);
    }
}
