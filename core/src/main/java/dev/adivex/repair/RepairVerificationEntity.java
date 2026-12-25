package dev.adivex.repair;

import dev.adivex.incident.IncidentEvidenceEntity;
import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Entity
@Immutable
@Table(name = "repair_verifications")
public class RepairVerificationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "evidence_id", nullable = false, updatable = false)
    private IncidentEvidenceEntity evidence;

    @Column(name = "verified_at", nullable = false, updatable = false)
    private Instant verifiedAt;

    // PostgreSQL stores JSONB. Hibernate uses JSON for our isolated H2 tests.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "report", nullable = false, updatable = false)
    private RepairVerificationReport report;

    protected RepairVerificationEntity() {
    }

    RepairVerificationEntity(IncidentEvidenceEntity evidence, RepairVerificationReport report) {
        this.evidence = evidence;
        this.report = report;
        this.verifiedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    SavedRepairVerification snapshot() {
        return new SavedRepairVerification(id, verifiedAt, report);
    }
}
