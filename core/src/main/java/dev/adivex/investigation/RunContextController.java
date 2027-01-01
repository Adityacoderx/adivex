package dev.adivex.investigation;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
public class RunContextController {

    private final RunContextService service;

    public RunContextController(RunContextService service) {
        this.service = service;
    }

    @GetMapping("/api/incidents/{incidentId}/runs/{runId}/context")
    public RunContext get(@PathVariable("incidentId") Long incidentId,
                          @PathVariable("runId") UUID runId) {
        return service.read(incidentId, runId);
    }
}
