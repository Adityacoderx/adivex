package dev.adivex.incident;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "incident_history")
public class IncidentHistoryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private IncidentEntity incident;

    @Enumerated(EnumType.STRING)
    @Column(name = "old_status")
    private IncidentStatus oldStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", nullable = false)
    private IncidentStatus newStatus;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    protected IncidentHistoryEntity() {
    }

    public IncidentHistoryEntity(
            IncidentEntity incident,
            IncidentStatus oldStatus,
            IncidentStatus newStatus,
            Instant changedAt) {

        this.incident = incident;
        this.oldStatus = oldStatus;
        this.newStatus = newStatus;
        this.changedAt = changedAt;
    }

    public IncidentHistory toDomain() {
        return new IncidentHistory(
                id,
                incident.getId(),
                oldStatus,
                newStatus,
                changedAt);
    }

}