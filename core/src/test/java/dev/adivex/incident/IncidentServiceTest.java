package dev.adivex.incident;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import jakarta.persistence.EntityManager;

@DataJpaTest(properties = {
    "spring.flyway.enabled=false",
    "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@Import({ IncidentService.class, IncidentRepository.class })
class IncidentServiceTest {

        @Autowired
        private IncidentService service;

        @Autowired
        private EntityManager entityManager;

        @Test
        void shouldCreateIncidentSuccessfully() {

                Incident incident = service.createIncident(
                                "payment-demo",
                                FailureType.PAYMENT_TIMEOUT,
                                IncidentSeverity.HIGH);

                assertNotNull(incident);
                assertNotNull(incident.id());
                assertTrue(incident.id() > 0);
                assertEquals("payment-demo", incident.serviceName());
                assertEquals(IncidentStatus.OPEN, incident.status());
                assertNotNull(incident.createdAt());
        }

        @Test
        void shouldRejectBlankServiceName() {

                IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                                () -> service.createIncident(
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
                entityManager.flush();
                entityManager.clear();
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
        @Test
void shouldCreateHistoryWhenIncidentIsCreated() {

    Incident incident = service.createIncident(
            "payment-demo",
            FailureType.PAYMENT_TIMEOUT,
            IncidentSeverity.HIGH
    );

    entityManager.flush();
    entityManager.clear();

    var history = service.getIncidentHistory(incident.id())
            .orElseThrow();

    assertEquals(1, history.size());

    IncidentHistory entry = history.getFirst();

    assertEquals(incident.id(), entry.incidentId());
    assertNull(entry.oldStatus());
    assertEquals(IncidentStatus.OPEN, entry.newStatus());
    assertEquals(incident.createdAt(), entry.changedAt());
}
@Test
void shouldTrackCompleteIncidentLifecycle() {

    Incident incident = service.createIncident(
            "payment-demo",
            FailureType.DUPLICATE_PAYMENT,
            IncidentSeverity.CRITICAL
    );

    service.updateStatus(incident.id(),
            IncidentStatus.INVESTIGATING).orElseThrow();

    service.updateStatus(incident.id(),
            IncidentStatus.RESOLVED).orElseThrow();

    service.updateStatus(incident.id(),
            IncidentStatus.CLOSED).orElseThrow();

    entityManager.flush();
    entityManager.clear();

    var history = service.getIncidentHistory(incident.id())
            .orElseThrow();

    assertEquals(4, history.size());

    assertEquals(IncidentStatus.OPEN,
            history.get(0).newStatus());

    assertEquals(IncidentStatus.INVESTIGATING,
            history.get(1).newStatus());

    assertEquals(IncidentStatus.RESOLVED,
            history.get(2).newStatus());

    assertEquals(IncidentStatus.CLOSED,
            history.get(3).newStatus());
}
@Test
void shouldNotCreateHistoryForInvalidTransition() {

    Incident incident = service.createIncident(
            "payment-demo",
            FailureType.PAYMENT_TIMEOUT,
            IncidentSeverity.HIGH
    );

    assertThrows(IllegalArgumentException.class,
            () -> service.updateStatus(
                    incident.id(),
                    IncidentStatus.CLOSED
            ));

    entityManager.flush();
    entityManager.clear();

    var history = service.getIncidentHistory(incident.id())
            .orElseThrow();

    assertEquals(1, history.size());

    assertEquals(IncidentStatus.OPEN,
            history.getFirst().newStatus());

    assertEquals(IncidentStatus.OPEN,
            service.getIncidentById(incident.id())
                    .orElseThrow().status());
}
}