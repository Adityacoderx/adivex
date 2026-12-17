package dev.adivex.incident;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Repository
public class IncidentRepository {

    private final IncidentJpaRepository jpaRepository;
    private final EntityManager entityManager;
    private final IncidentHistoryJpaRepository historyRepository;

    public IncidentRepository(
            IncidentJpaRepository jpaRepository,
            EntityManager entityManager,
            IncidentHistoryJpaRepository historyRepository) {

        this.jpaRepository = jpaRepository;
        this.entityManager = entityManager;
        this.historyRepository = historyRepository;
    }

    @Transactional
    public Incident create(Incident incident) {

        IncidentEntity entity = new IncidentEntity(
                incident.serviceName(),
                incident.failureType(),
                incident.severity(),
                incident.status(),
                incident.createdAt());

        IncidentEntity saved = jpaRepository.save(entity);

        IncidentHistoryEntity history = new IncidentHistoryEntity(
                saved,
                null,
                incident.status(),
                incident.createdAt());

        historyRepository.save(history);

        return saved.toDomain();
    }

    @Transactional(readOnly = true)
    public Optional<Incident> findById(Long id) {

        return jpaRepository.findById(id)
                .map(IncidentEntity::toDomain);
    }

    @Transactional(readOnly = true)
    public List<Incident> findAll() {

        return jpaRepository.findAll()
                .stream()
                .map(IncidentEntity::toDomain)
                .toList();
    }

    @Transactional
    public Optional<Incident> updateStatus(
            Long id,
            IncidentStatus newStatus) {

        IncidentEntity entity = entityManager.find(
                IncidentEntity.class,
                id,
                LockModeType.PESSIMISTIC_WRITE);

        if (entity == null) {
            return Optional.empty();
        }

        IncidentStatus oldStatus = entity.toDomain().status();

        entity.updateStatus(newStatus);

        IncidentHistoryEntity history = new IncidentHistoryEntity(
                entity,
                oldStatus,
                newStatus,
                Instant.now().truncatedTo(ChronoUnit.MICROS));

        historyRepository.save(history);

        return Optional.of(entity.toDomain());
    }
    @Transactional(readOnly = true)
public List<IncidentHistory> findHistoryByIncidentId(
        Long incidentId) {

    return historyRepository
            .findByIncident_IdOrderByChangedAtAscIdAsc(incidentId)
            .stream()
            .map(IncidentHistoryEntity::toDomain)
            .toList();
}
@Transactional(readOnly = true)
public Optional<Incident> findActiveIncident(
        String serviceName,
        FailureType failureType) {

    return jpaRepository
            .findFirstByServiceNameAndFailureTypeAndStatusInOrderByIdDesc(
                    serviceName,
                    failureType,
                    List.of(
                            IncidentStatus.OPEN,
                            IncidentStatus.INVESTIGATING
                    )
            )
            .map(IncidentEntity::toDomain);
}
}