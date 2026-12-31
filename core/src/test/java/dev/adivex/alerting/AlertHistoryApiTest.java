package dev.adivex.alerting;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AlertHistoryController.class)
@ActiveProfiles("observability")
@Import({AlertHistory.class, SimpleMeterRegistry.class, AlertHistoryApiTest.TestDatabase.class})
class AlertHistoryApiTest {

    private static final String PATH = "/api/incidents/{id}/alerts";

    @Autowired MockMvc mvc;

    // Isolated read fixtures. AlertHistoryPostgresIT exercises the actual V6 schema.
    @TestConfiguration(proxyBeanMethods = false)
    static class TestDatabase {
        @Bean(destroyMethod = "shutdown")
        EmbeddedDatabase testDatabaseConnection() {
            return new EmbeddedDatabaseBuilder().generateUniqueName(true)
                    .setType(EmbeddedDatabaseType.H2).build();
        }

        @Bean
        JdbcTemplate jdbcTemplate(EmbeddedDatabase db) {
            var jdbc = new JdbcTemplate(db);
            jdbc.execute("CREATE TABLE incidents (id BIGINT PRIMARY KEY)");
            jdbc.execute("INSERT INTO incidents VALUES (4), (5), (6)");
            jdbc.execute("""
                    CREATE TABLE alertmanager_events (
                        id BIGINT PRIMARY KEY, alert_name VARCHAR(64), fingerprint VARCHAR(16),
                        severity VARCHAR(16), phase VARCHAR(8), starts_at TIMESTAMP WITH TIME ZONE,
                        ends_at TIMESTAMP WITH TIME ZONE, received_at TIMESTAMP WITH TIME ZONE,
                        candidate_incident_id BIGINT)
                    """);
            jdbc.execute("""
                    INSERT INTO alertmanager_events VALUES
                    (10,'AdivexDuplicateCharges','1111222233334444','critical','firing',
                     '2026-01-01 00:00:00+00',NULL,'2026-01-01 00:03:00+00',4),
                    (11,'AdivexDuplicateCharges','1111222233334444','critical','resolved',
                     '2026-01-01 00:00:00+00','2026-01-01 00:02:00+00','2026-01-01 00:03:00+00',4),
                    (12,'AdivexPaymentTimeout','5555666677778888','warning','firing',
                     '2026-01-01 00:00:00+00',NULL,'2026-01-01 00:03:00+00',5),
                    (13,'AdivexCoreUnavailable','9999000011112222','critical','firing',
                     '2026-01-01 00:00:00+00',NULL,'2026-01-01 00:03:00+00',NULL)
                    """);
            return jdbc;
        }
    }

    @Test
    void listsOnlyCandidateEventsWithBothPhasesAndStableTieBreaking() throws Exception {
        mvc.perform(get(PATH, 4)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(11))
                .andExpect(jsonPath("$[0].phase").value("resolved"))
                .andExpect(jsonPath("$[0].endsAt").value("2026-01-01T00:02:00Z"))
                .andExpect(jsonPath("$[1].id").value(10))
                .andExpect(jsonPath("$[1].phase").value("firing"))
                .andExpect(jsonPath("$[1].endsAt").isEmpty());
    }

    @Test
    void paginatesWithoutRepeatingATiedRow() throws Exception {
        mvc.perform(get(PATH, 4).param("size", "1").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(10));
        mvc.perform(get(PATH, 4).param("size", "1").param("page", "2"))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @Test
    void distinguishesAnEmptyHistoryFromAnUnknownIncident() throws Exception {
        mvc.perform(get(PATH, 6)).andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(get(PATH, 77)).andExpect(status().isNotFound());
    }

    @Test
    void readsOneEventWithoutExposingOtherIncidentsOrUnlinkedRows() throws Exception {
        mvc.perform(get(PATH + "/{eventId}", 5, 12)).andExpect(status().isOk())
                .andExpect(jsonPath("$.candidateIncidentId").value(5))
                .andExpect(jsonPath("$.alertName").value("AdivexPaymentTimeout"))
                .andExpect(jsonPath("$.severity").value("warning"))
                .andExpect(jsonPath("$.fingerprint").value("5555666677778888"));
        for (int eventId : new int[]{12, 13, 77}) {
            mvc.perform(get(PATH + "/{eventId}", 4, eventId)).andExpect(status().isNotFound());
        }
    }

    @ParameterizedTest
    @CsvSource({"-1,20", "0,0", "0,101", "2147483647,100", "abc,20"})
    void rejectsInvalidPagination(String page, String size) throws Exception {
        mvc.perform(get(PATH, 4).param("page", page).param("size", size))
                .andExpect(status().isBadRequest());
    }

    @Test
    void doesNotAcceptWrites() throws Exception {
        mvc.perform(post(PATH, 4)).andExpect(status().isMethodNotAllowed());
    }
}
