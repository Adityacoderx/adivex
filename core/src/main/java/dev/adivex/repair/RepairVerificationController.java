package dev.adivex.repair;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/incidents")
public class RepairVerificationController {

    private final RepairVerificationService service;
    private final RepairVerificationHistory history;

    public RepairVerificationController(
            RepairVerificationService service,
            RepairVerificationHistory history) {
        this.service = service;
        this.history = history;
    }

    @PostMapping("/{incidentId}/runs/{runId}/verify")
    public SavedRepairVerification verify(
            @PathVariable("incidentId") Long incidentId,
            @PathVariable("runId") UUID runId) {
        return service.verify(incidentId, runId);
    }

    @GetMapping("/{incidentId}/repairs")
    public List<SavedRepairVerification> history(
            @PathVariable("incidentId") Long incidentId,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return history.list(incidentId, page, size);
    }

    @GetMapping("/{incidentId}/repairs/{verificationId}")
    public SavedRepairVerification get(
            @PathVariable("incidentId") Long incidentId,
            @PathVariable("verificationId") Long verificationId) {
        return history.get(incidentId, verificationId);
    }
}
