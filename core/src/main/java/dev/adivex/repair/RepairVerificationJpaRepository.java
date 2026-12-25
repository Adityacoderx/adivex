package dev.adivex.repair;

import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

// Expose only the operations used by the history service.
public interface RepairVerificationJpaRepository
        extends Repository<RepairVerificationEntity, Long> {

    RepairVerificationEntity save(RepairVerificationEntity verification);

    List<RepairVerificationEntity> findByEvidence_Incident_IdOrderByVerifiedAtDescIdDesc(
            Long incidentId, Pageable pageable);

    Optional<RepairVerificationEntity> findByIdAndEvidence_Incident_Id(
            Long id, Long incidentId);
}
