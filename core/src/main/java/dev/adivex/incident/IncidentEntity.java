package dev.adivex.incident;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "incidents")
public class IncidentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String serviceName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FailureType failureType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IncidentSeverity severity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IncidentStatus status;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected IncidentEntity() {
    }

    public IncidentEntity(
            String serviceName,
            FailureType failureType,
            IncidentSeverity severity,
            IncidentStatus status,
            Instant createdAt) {

        this.serviceName = serviceName;
        this.failureType = failureType;
        this.severity = severity;
        this.status = status;
        this.createdAt = createdAt;
    }

    public Incident toDomain() {
        return new Incident(
                id,
                serviceName,
                failureType,
                severity,
                status,
                createdAt);
    }

    public void updateStatus(IncidentStatus newStatus) {
        this.status = toDomain().withStatus(newStatus).status();
    }
    public Long getId() {
    return id;
}
}