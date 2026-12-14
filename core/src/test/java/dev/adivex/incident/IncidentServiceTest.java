package dev.adivex.incident;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IncidentServiceTest {

    private final IncidentRepository repository = new IncidentRepository();

    private final IncidentService service = new IncidentService(repository);

    @Test
    void shouldCreateIncidentSuccessfully() {

        Incident incident = service.createIncident(
                "payment-demo",
                FailureType.PAYMENT_TIMEOUT,
                IncidentSeverity.HIGH);

        assertNotNull(incident);
        assertEquals(1L, incident.id());
        assertEquals("payment-demo", incident.serviceName());
        assertEquals(IncidentStatus.OPEN, incident.status());
        assertNotNull(incident.createdAt());
    }

    @Test
    void shouldRejectBlankServiceName() {

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () -> service.createIncident(
                "",
                FailureType.PAYMENT_TIMEOUT,
                IncidentSeverity.HIGH));

        assertEquals(
                "Service name is required",
                exception.getMessage());
    }

    @Test
    void shouldFindIncidentById() {

        Incident incident = service.createIncident(
                "payment-demo",
                FailureType.PAYMENT_TIMEOUT,
                IncidentSeverity.HIGH);

        Incident found = service.getIncidentById(incident.id())
                .orElseThrow();

        assertEquals(incident, found);
    }

    @Test
    void shouldUpdateIncidentStatus() {

        Incident incident = service.createIncident(
                "payment-demo",
                FailureType.PAYMENT_TIMEOUT,
                IncidentSeverity.HIGH);

        Incident updated = service.updateStatus(
                incident.id(),
                IncidentStatus.INVESTIGATING).orElseThrow();

        assertEquals(IncidentStatus.INVESTIGATING, updated.status());
        assertEquals(incident.id(), updated.id());
        assertEquals(incident.createdAt(), updated.createdAt());
        assertEquals(IncidentStatus.OPEN, incident.status());

        assertEquals(updated,
                service.getIncidentById(incident.id()).orElseThrow());
    }

    @Test
    void shouldRejectInvalidStatusTransition() {

        Incident incident = service.createIncident(
                "payment-demo",
                FailureType.PAYMENT_TIMEOUT,
                IncidentSeverity.HIGH);

        assertThrows(IllegalArgumentException.class, () -> service.updateStatus(
                incident.id(),
                IncidentStatus.CLOSED));

        Incident saved = service.getIncidentById(incident.id())
                .orElseThrow();

        assertEquals(IncidentStatus.OPEN, saved.status());
    }

    @Test
    void shouldReturnEmptyForMissingIncident() {

        assertTrue(service.getIncidentById(999L).isEmpty());

        assertTrue(service.updateStatus(
                999L,
                IncidentStatus.INVESTIGATING).isEmpty());
    }
}