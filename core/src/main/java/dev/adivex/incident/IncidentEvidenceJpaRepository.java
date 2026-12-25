package dev.adivex.incident;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentEvidenceJpaRepository
        extends JpaRepository<IncidentEvidenceEntity, Long> {

    List<IncidentEvidenceEntity>
        findByIncident_IdOrderByRecordedAtAscIdAsc(
                Long incidentId);

    Optional<IncidentEvidenceEntity> findByIncident_IdAndRunId(
            Long incidentId, UUID runId);
}
