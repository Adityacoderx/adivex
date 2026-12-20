package dev.adivex.incident;

import dev.adivex.detection.DetectedFailure;
import dev.adivex.detection.PaymentMetrics;

import jakarta.persistence.EntityManager;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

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

        IncidentEntity incident = entityManager.getReference(
                IncidentEntity.class,
                incidentId);

        IncidentEvidenceEntity evidence =
                new IncidentEvidenceEntity(
                        incident,
                        runId,
                        metrics,
                        failure,
                        recordedAt);

        jpaRepository.save(evidence);
    }

    @Transactional(readOnly = true)
    public List<IncidentEvidence> findByIncidentId(
            Long incidentId) {

        return jpaRepository
                .findByIncident_IdOrderByRecordedAtAscIdAsc(
                        incidentId)
                .stream()
                .map(IncidentEvidenceEntity::toDomain)
                .toList();
    }
}