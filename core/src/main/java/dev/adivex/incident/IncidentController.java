package dev.adivex.incident;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.http.HttpStatus;
import java.util.List;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestMapping;

@RestController
@RequestMapping("/api/incidents")
public class IncidentController {

    private final IncidentService service;

    public IncidentController(IncidentService service) {
        this.service = service;
    }

    public record CreateIncidentRequest(
            String serviceName,
            FailureType failureType,
            IncidentSeverity severity) {
    }

    public record UpdateStatusRequest(
            IncidentStatus status) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Incident createIncident(@RequestBody CreateIncidentRequest request) {
        return service.createIncident(
                request.serviceName(),
                request.failureType(),
                request.severity());
    }

    @GetMapping
    public List<Incident> getAllIncidents() {
        return service.getAllIncidents();
    }

    @GetMapping("/{id}")
    public ResponseEntity<Incident> getIncidentById(
            @PathVariable Long id) {

        return ResponseEntity.of(service.getIncidentById(id));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<Incident> updateStatus(
            @PathVariable Long id,
            @RequestBody UpdateStatusRequest request) {

        return ResponseEntity.of(
                service.updateStatus(id, request.status()));
    }

    @GetMapping("/{id}/history")
    public ResponseEntity<List<IncidentHistory>> getIncidentHistory(
            @PathVariable Long id) {

        return ResponseEntity.of(
                service.getIncidentHistory(id));
    }
}