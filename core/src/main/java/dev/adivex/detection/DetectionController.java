package dev.adivex.detection;

import dev.adivex.incident.Incident;

import java.util.List;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;

@RestController
@RequestMapping("/api/detection")
public class DetectionController {

    private final DetectionService detectionService;

    public DetectionController(
            DetectionService detectionService) {

        this.detectionService = detectionService;
    }

    @PostMapping("/payments")
    public List<Incident> detectPayments(
            @RequestBody PaymentMetrics metrics) {

        return detectionService
                .detectAndCreateIncidents(metrics);
    }
    @PostMapping("/payments/replay/{strategy}")
public List<Incident> detectFromReplay(
        @PathVariable String strategy) {

    return detectionService.detectFromReplay(strategy);
}
}