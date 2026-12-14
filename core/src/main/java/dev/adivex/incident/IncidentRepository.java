package dev.adivex.incident;

import java.util.List;
import java.util.ArrayList;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class IncidentRepository {

    private final ConcurrentHashMap<Long, Incident> incidents = new ConcurrentHashMap<>();

    public Incident save(Incident incident) {
        incidents.put(incident.id(), incident);
        return incident;
    }

    public Optional<Incident> findById(Long id) {
        return Optional.ofNullable(incidents.get(id));
    }

    public List<Incident> findAll() {
        return new ArrayList<>(incidents.values());
    }

    public Optional<Incident> updateStatus(
            Long id,
            IncidentStatus newStatus) {

        Incident updated = incidents.computeIfPresent(
                id,
                (key, incident) -> incident.withStatus(newStatus));

        return Optional.ofNullable(updated);
    }

}