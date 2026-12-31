package dev.adivex.alerting;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@Profile("observability")
@RequestMapping("/api/incidents/{incidentId}/alerts")
public class AlertHistoryController {

    private final AlertHistory history;

    public AlertHistoryController(AlertHistory history) {
        this.history = history;
    }

    @GetMapping
    public List<StoredAlertEvent> list(
            @PathVariable("incidentId") long incidentId,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return history.list(incidentId, page, size);
    }

    @GetMapping("/{eventId}")
    public StoredAlertEvent get(
            @PathVariable("incidentId") long incidentId,
            @PathVariable("eventId") long eventId) {
        return history.find(incidentId, eventId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No alert event with that ID for this incident"));
    }
}
