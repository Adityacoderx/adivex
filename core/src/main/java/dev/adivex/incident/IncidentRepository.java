package dev.adivex.incident;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class IncidentRepository {

    private final IncidentJpaRepository jpaRepository;
    private final EntityManager entityManager;

    public IncidentRepository(
            IncidentJpaRepository jpaRepository,
            EntityManager entityManager) {

        this.jpaRepository = jpaRepository;
        this.entityManager = entityManager;
    }

    @Transactional
    public Incident create(Incident incident) {

        IncidentEntity entity = new IncidentEntity(
                incident.serviceName(),
                incident.failureType(),
                incident.severity(),
                incident.status(),
                incident.createdAt()
        );

        return jpaRepository.save(entity).toDomain();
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
                LockModeType.PESSIMISTIC_WRITE
        );

        if (entity == null) {
            return Optional.empty();
        }

        entity.updateStatus(newStatus);

        return Optional.of(entity.toDomain());
    }
}