package dev.adivex.incident;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentHistoryJpaRepository
        extends JpaRepository<IncidentHistoryEntity, Long> {

    List<IncidentHistoryEntity>
        findByIncident_IdOrderByChangedAtAscIdAsc(Long incidentId);
}