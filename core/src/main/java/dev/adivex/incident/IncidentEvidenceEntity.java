package dev.adivex.incident;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.Immutable;
import dev.adivex.detection.DetectedFailure;
import dev.adivex.detection.PaymentMetrics;
import java.time.temporal.ChronoUnit;

@Entity
@Immutable
@Table(
    name = "incident_evidence",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uq_incident_evidence_run",
            columnNames = {"incident_id", "run_id"}
        )
    }
)
public class IncidentEvidenceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private IncidentEntity incident;

    @Column(name = "run_id", nullable = false)
    private UUID runId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String strategy;

    @Column(nullable = false)
    private int orders;

    @Column(nullable = false)
    private int acknowledged;

    @Column(nullable = false)
    private int charges;

    @Column(nullable = false)
    private int duplicates;

    @Column(nullable = false)
    private int missing;

    @Column(name = "affected_count", nullable = false)
    private int affectedCount;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "detected_severity",
            nullable = false, length = 20)
    private IncidentSeverity detectedSeverity;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    protected IncidentEvidenceEntity() {
    }
    public IncidentEvidenceEntity(
        IncidentEntity incident,
        UUID runId,
        PaymentMetrics metrics,
        DetectedFailure failure,
        Instant recordedAt) {

    this.incident = incident;
    this.runId = runId;
    this.strategy = metrics.strategy();
    this.orders = metrics.orders();
    this.acknowledged = metrics.acknowledged();
    this.charges = metrics.charges();
    this.duplicates = metrics.duplicates();
    this.missing = metrics.missing();
    this.affectedCount = failure.affectedCount();
    this.reason = failure.reason();
    this.detectedSeverity = failure.severity();
    this.recordedAt = recordedAt.truncatedTo(ChronoUnit.MICROS);
}

public IncidentEvidence toDomain() {
    return new IncidentEvidence(
            id,
            incident.getId(),
            runId,
            strategy,
            orders,
            acknowledged,
            charges,
            duplicates,
            missing,
            affectedCount,
            reason,
            detectedSeverity,
            recordedAt);
}
}