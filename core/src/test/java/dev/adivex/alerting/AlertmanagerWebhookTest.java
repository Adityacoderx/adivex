package dev.adivex.alerting;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.context.annotation.Import;
import dev.adivex.incident.FailureType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = AlertmanagerWebhookController.class,
        properties = "adivex.alertmanager.enabled=true")
@ActiveProfiles("observability")
@Import(SimpleMeterRegistry.class)
class AlertmanagerWebhookTest {
    private static final String URL = "/api/webhooks/alertmanager";
    private static final String TOKEN = (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
    private static final String ITEM = """
            {"status":"firing","fingerprint":"c001cafe11112222",
             "startsAt":"2026-12-29T19:52:00Z","endsAt":"0001-01-01T00:00:00Z",
             "labels":{"alertname":"AdivexMissingCharges","severity":"critical",
                       "job":"adivex-core","failure_type":"missing_payment"},
             "annotations":{"summary":"Example"}}
            """;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @MockitoBean AlertEventStore store;

    @DynamicPropertySource
    static void token(DynamicPropertyRegistry registry) {
        registry.add("adivex.alertmanager.token", () -> TOKEN);
    }

    private String group(String phase, String... items) {
        return """
                {"receiver":"adivex-local","version":"4","truncatedAlerts":0,
                 "status":"%s","alerts":[%s]}
                """.formatted(phase, String.join(",", items));
    }

    private MockHttpServletRequestBuilder request(String json) {
        return post(URL).contentType("application/json")
                .header("Authorization", "Bearer " + TOKEN).content(json);
    }

    private String resolved() {
        return ITEM.replace("firing", "resolved")
                .replace("0001-01-01T00:00:00Z", "2026-12-29T19:54:00Z");
    }

    @Test
    void acceptsFiringAndReturnsCountsForRedelivery() throws Exception {
        when(store.append(anyList())).thenReturn(1, 0);
        String body = group("firing", ITEM);
        mvc.perform(request(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(1))
                .andExpect(jsonPath("$.inserted").value(1));
        mvc.perform(request(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicates").value(1));
        verify(store, times(2)).append(argThat(events -> events.size() == 1
                && events.getFirst().paymentFailure() == FailureType.MISSING_PAYMENT
                && events.getFirst().endsAt() == null));
    }

    @Test
    void handlesIndividualStatusesInMixedGroups() throws Exception {
        when(store.append(anyList())).thenReturn(2);
        String second = resolved().replace("c001cafe", "deadbeef");
        mvc.perform(request(group("firing", ITEM, second))).andExpect(status().isOk())
                .andExpect(jsonPath("$.inserted").value(2));
        verify(store).append(argThat(events -> events.size() == 2
                && events.getFirst().status().equals("firing")
                && events.getLast().status().equals("resolved")
                && events.getLast().endsAt() != null));
    }

    @Test
    void acceptsAllFourLocalRules() throws Exception {
        for (String item : new String[]{
                ITEM,
                ITEM.replace("MissingCharges", "DuplicateCharges").replace("missing_payment", "duplicate_payment"),
                ITEM.replace("MissingCharges", "PaymentTimeout").replace("missing_payment", "payment_timeout")
                        .replace("critical", "warning"),
                ITEM.replace("MissingCharges", "CoreUnavailable")
                        .replace(",\"failure_type\":\"missing_payment\"", "")}) {
            mvc.perform(request(group("firing", item))).andExpect(status().isOk());
        }
        verify(store, times(4)).append(anyList());
    }

    @Test
    void acceptsResolutionWithRealEndTime() throws Exception {
        mvc.perform(request(group("resolved", resolved()))).andExpect(status().isOk());
        verify(store).append(argThat(events -> events.getFirst().endsAt()
                .isAfter(events.getFirst().startsAt())));
    }

    @Test
    void requiresOneCorrectBearerBeforeParsing() throws Exception {
        mvc.perform(post(URL).contentType("application/json").content("{"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(URL).contentType("application/json").header("Authorization", "Bearer wrong")
                .content(group("firing", ITEM))).andExpect(status().isUnauthorized());
        mvc.perform(request(group("firing", ITEM)).header("Authorization", "Bearer wrong"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(store);
    }

    @Test
    void refusesAnUnconfiguredToken() {
        assertThrows(IllegalStateException.class,
                () -> new AlertmanagerWebhookController(mapper, store, ""));
    }

    @Test
    void rejectsUnknownRulesForeignSourcesAndBadLabelsBeforeWritingAnyItem() throws Exception {
        for (String bad : new String[]{
                ITEM.replace("adivex-core", "foreign"),
                ITEM.replace("AdivexMissingCharges", "Unknown"),
                ITEM.replace("critical", "warning"),
                ITEM.replace("missing_payment", "duplicate_payment"),
                ITEM.replace("c001cafe", "not-valid"),
                ITEM.replace("2026-12-29", "not-a-date")}) {
            mvc.perform(request(group("firing", ITEM, bad))).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(store);
    }

    @Test
    void rejectsMalformedTruncatedOrInconsistentGroups() throws Exception {
        String body = group("firing", ITEM);
        for (String bad : new String[]{
                "", "{", "null", body + " {}", body.replace("\"4\"", "\"4\",\"version\":\"4\""),
                body.replace("\"4\"", "\"3\""), body.replace("adivex-local", "foreign"),
                body.replace("truncatedAlerts\":0", "truncatedAlerts\":1"),
                group("firing"), group("resolved", ITEM), group("firing", resolved()),
                group("resolved", resolved().replace("19:54", "19:51"))}) {
            mvc.perform(request(bad)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(store);
    }

    @Test
    void limitsBatchSizeAndBodySize() throws Exception {
        mvc.perform(request(group("firing", java.util.Collections.nCopies(65, ITEM).toArray(String[]::new))))
                .andExpect(status().isBadRequest());
        mvc.perform(request("x".repeat(131073))).andExpect(status().is(413));
        mvc.perform(request("{}").contentType("text/plain")).andExpect(status().isUnsupportedMediaType());
        verifyNoInteractions(store);
    }
}
