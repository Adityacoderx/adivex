package dev.adivex.repair;

import dev.adivex.incident.IncidentEvidenceEntity;
import dev.adivex.incident.IncidentJpaRepository;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class RepairVerificationHistory {

    private final RepairVerificationJpaRepository verifications;
    private final IncidentJpaRepository incidents;
    private final EntityManager entityManager;

    public RepairVerificationHistory(
            RepairVerificationJpaRepository verifications,
            IncidentJpaRepository incidents,
            EntityManager entityManager) {
        this.verifications = verifications;
        this.incidents = incidents;
        this.entityManager = entityManager;
    }

    @Transactional
    public SavedRepairVerification append(RepairVerificationReport report) {
        var evidence = entityManager.getReference(IncidentEvidenceEntity.class, report.evidenceId());
        return verifications.save(new RepairVerificationEntity(evidence, report)).snapshot();
    }

    @Transactional(readOnly = true)
    public List<SavedRepairVerification> list(Long incidentId, int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Use a non-negative page, size from 1 to 100 and a valid offset");
        }
        if (!incidents.existsById(incidentId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found");
        }
        return verifications.findByEvidence_Incident_IdOrderByVerifiedAtDescIdDesc(
                        incidentId, PageRequest.of(page, size))
                .stream()
                .map(RepairVerificationEntity::snapshot)
                .toList();
    }

    @Transactional(readOnly = true)
    public SavedRepairVerification get(Long incidentId, Long verificationId) {
        return verifications.findByIdAndEvidence_Incident_Id(verificationId, incidentId)
                .map(RepairVerificationEntity::snapshot)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No verification with that ID for this incident"));
    }
}
