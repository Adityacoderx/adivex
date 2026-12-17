package dev.adivex.incident;

import java.util.List;
import java.util.Optional;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;

@Service
public class IncidentService {

    private final IncidentRepository repository;


    public IncidentService(IncidentRepository repository) {
        this.repository = repository;
    }

    public Incident createIncident(
            String serviceName,
            FailureType failureType,
            IncidentSeverity severity) {
        if (serviceName == null || serviceName.isBlank()) {
            throw new IllegalArgumentException(
                    "Service name is required");
        }

        if (failureType == null) {
            throw new IllegalArgumentException(
                    "Failure type is required");
        }

        if (severity == null) {
            throw new IllegalArgumentException(
                    "Severity is required");
        }

        Incident incident = new Incident(
                null,
                serviceName,
                failureType,
                severity,
                IncidentStatus.OPEN,
                Instant.now().truncatedTo(ChronoUnit.MICROS));

        return repository.create(incident);
    }

    public List<Incident> getAllIncidents() {
        return repository.findAll();
    }

    public Optional<Incident> getIncidentById(Long id) {
        return repository.findById(id);
    }

    public Optional<Incident> updateStatus(
            Long id,
            IncidentStatus newStatus) {

        return repository.updateStatus(id, newStatus);
    }
    public Optional<List<IncidentHistory>> getIncidentHistory(
        Long incidentId) {

    return repository.findById(incidentId)
            .map(incident ->
                    repository.findHistoryByIncidentId(incidentId));
}
public Incident findOrCreateIncident(
        String serviceName,
        FailureType failureType,
        IncidentSeverity severity) {

    return repository
            .findActiveIncident(serviceName, failureType)
            .orElseGet(() -> createIncident(
                    serviceName,
                    failureType,
                    severity
            ));
}
}
