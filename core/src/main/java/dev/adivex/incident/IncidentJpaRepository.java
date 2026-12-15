package dev.adivex.incident;

import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentJpaRepository
        extends JpaRepository<IncidentEntity, Long> {

}