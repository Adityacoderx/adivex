package dev.adivex.incident;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentEvidenceJpaRepository
        extends JpaRepository<IncidentEvidenceEntity, Long> {

    List<IncidentEvidenceEntity>
        findByIncident_IdOrderByRecordedAtAscIdAsc(
                Long incidentId);
}