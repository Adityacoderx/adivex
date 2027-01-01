package dev.adivex.repair;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** Use the evidence FK and the ordering of idx_repair_verifications_evidence_time. */
@Repository
public class RunVerificationReader {

    private final EntityManager em;

    public RunVerificationReader(EntityManager em) {
        this.em = em;
    }

    public Optional<SavedRepairVerification> latestForEvidence(Long evidenceId) {
        return em.createQuery("""
                        select v from RepairVerificationEntity v
                        where v.evidence.id = :evidenceId
                        order by v.verifiedAt desc, v.id desc
                        """, RepairVerificationEntity.class)
                .setParameter("evidenceId", evidenceId)
                .setMaxResults(1)
                .getResultList().stream().findFirst()
                .map(RepairVerificationEntity::snapshot);
    }
}
