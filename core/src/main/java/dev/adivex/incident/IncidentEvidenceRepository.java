package dev.adivex.incident;

import dev.adivex.detection.DetectedFailure;
import dev.adivex.detection.PaymentMetrics;
import dev.adivex.tournament.TournamentConfig;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class IncidentEvidenceRepository {

    private final IncidentEvidenceJpaRepository jpaRepository;
    private final EntityManager entityManager;

    public IncidentEvidenceRepository(
            IncidentEvidenceJpaRepository jpaRepository,
            EntityManager entityManager) {

        this.jpaRepository = jpaRepository;
        this.entityManager = entityManager;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void save(
            Long incidentId,
            UUID runId,
            PaymentMetrics metrics,
            DetectedFailure failure,
            Instant recordedAt) {

        save(incidentId, runId, metrics, failure, recordedAt, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void save(
            Long incidentId,
            UUID runId,
            PaymentMetrics metrics,
            DetectedFailure failure,
            Instant recordedAt,
            TournamentConfig simulationConfig) {

        IncidentEntity incident = entityManager.getReference(
                IncidentEntity.class, incidentId);

        IncidentEvidenceEntity evidence = new IncidentEvidenceEntity(
                incident, runId, metrics, failure, recordedAt, simulationConfig);

        jpaRepository.save(evidence);
    }

    @Transactional(readOnly = true)
    public Optional<IncidentEvidence> findByIncidentIdAndRunId(
            Long incidentId, UUID runId) {

        return jpaRepository.findByIncident_IdAndRunId(incidentId, runId)
                .map(IncidentEvidenceEntity::toDomain);
    }

    @Transactional(readOnly = true)
    public List<IncidentEvidence> findByIncidentId(Long incidentId) {
        return jpaRepository
                .findByIncident_IdOrderByRecordedAtAscIdAsc(incidentId)
                .stream()
                .map(IncidentEvidenceEntity::toDomain)
                .toList();
    }
}
