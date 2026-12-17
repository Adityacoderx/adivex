package dev.adivex.incident;

import java.util.Collection;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentJpaRepository
        extends JpaRepository<IncidentEntity, Long> {

    Optional<IncidentEntity>
        findFirstByServiceNameAndFailureTypeAndStatusInOrderByIdDesc(
                String serviceName,
                FailureType failureType,
                Collection<IncidentStatus> statuses);
                
}