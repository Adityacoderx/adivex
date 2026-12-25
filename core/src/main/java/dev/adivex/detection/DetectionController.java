package dev.adivex.detection;

import dev.adivex.incident.Incident;
import dev.adivex.tournament.TournamentConfig;

import java.util.List;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/detection")
public class DetectionController {

    private final DetectionService detectionService;

    public DetectionController(DetectionService detectionService) {
        this.detectionService = detectionService;
    }

    @PostMapping("/payments")
    public List<Incident> detectPayments(@RequestBody PaymentMetrics metrics) {
        return detectionService.detectAndCreateIncidents(metrics);
    }

    @PostMapping("/payments/replay/{strategy}")
    public List<Incident> detectFromReplay(@PathVariable("strategy") String strategy) {
        return detectionService.detectFromReplay(strategy);
    }

    @PostMapping("/payments/simulation/{strategy}")
    public SimulationDetectionResult detectFromSimulation(
            @PathVariable("strategy") String strategy,
            @RequestParam("orders") int orders,
            @RequestParam("failureRatePercent") int failureRatePercent,
            @RequestParam("scenario") TournamentConfig.Scenario scenario,
            @RequestParam("seed") long seed) {

        var config = new TournamentConfig(orders, failureRatePercent, scenario, seed);
        return detectionService.detectFromSimulation(strategy, config);
    }
}
