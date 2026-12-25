package dev.adivex.repair;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/incidents")
public class RepairVerificationController {

    private final RepairVerificationService service;

    public RepairVerificationController(RepairVerificationService service) {
        this.service = service;
    }

    @PostMapping("/{incidentId}/runs/{runId}/verify")
    public RepairVerificationReport verify(
            @PathVariable("incidentId") Long incidentId,
            @PathVariable("runId") UUID runId) {
        return service.verify(incidentId, runId);
    }
}
