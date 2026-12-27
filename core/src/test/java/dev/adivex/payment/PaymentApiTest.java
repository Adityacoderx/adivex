package dev.adivex.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Real HTTP mapping, JSON parser and service. Only the ledger is mocked.
@WebMvcTest(PaymentController.class)
@Import(PaymentIdempotencyService.class)
class PaymentApiTest {

    private static final String URL = "/api/payments";
    private static final String HEADER = "Idempotency-Key";
    private static final String KEY = "demo-payment-42";
    private static final String INPUT = """
            {"orderId":"ORDER-42","amountPaise":100000}
            """;
    private static final Instant CREATED = Instant.parse("2026-12-28T01:00:00.123456Z");

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @MockitoBean private PaymentLedgerRepository ledger;

    private MockHttpServletRequestBuilder payment(String body) {
        return post(URL).contentType(MediaType.APPLICATION_JSON).header(HEADER, KEY).content(body);
    }

    private void existingReceipt() {
        var row = new PaymentLedgerEntity();
        ReflectionTestUtils.setField(row, "id", 37L);
        ReflectionTestUtils.setField(row, "idempotencyKey", KEY);
        ReflectionTestUtils.setField(row, "orderId", "ORDER-42");
        ReflectionTestUtils.setField(row, "amountPaise", 100_000L);
        ReflectionTestUtils.setField(row, "createdAt", CREATED);
        when(ledger.findByIdempotencyKey(KEY)).thenReturn(Optional.of(row));
    }

    @Test
    void firstChargeAndRetryHaveDifferentStatusesAndTheSameReceipt() throws Exception {
        existingReceipt();
        when(ledger.insertIfAbsent(KEY, "ORDER-42", 100_000L)).thenReturn(1, 0);
        var first = mvc.perform(payment(INPUT))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotency-Replayed", "false"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn().getResponse();
        var second = mvc.perform(payment("""
                        {"amountPaise":100000,"orderId":"ORDER-42"}
                        """))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andReturn().getResponse();
        var expected = new PaymentReceipt(37L, "ORDER-42", 100_000L, CREATED);
        assertEquals(expected, json.readValue(first.getContentAsByteArray(), PaymentReceipt.class));
        assertEquals(4, json.readTree(first.getContentAsByteArray()).size());
        assertArrayEquals(first.getContentAsByteArray(), second.getContentAsByteArray());
        verify(ledger, times(2)).insertIfAbsent(KEY, "ORDER-42", 100_000L);
    }

    @Test
    void changingAmountByOnePaisaReturnsConflict() throws Exception {
        existingReceipt();
        when(ledger.insertIfAbsent(KEY, "ORDER-42", 100_001L)).thenReturn(0);
        mvc.perform(payment(INPUT.replace("100000", "100001")))
                .andExpect(status().isConflict());
    }

    @Test
    void anotherOrderCannotReuseTheKey() throws Exception {
        existingReceipt();
        when(ledger.insertIfAbsent(KEY, "ORDER-43", 100_000L)).thenReturn(0);
        mvc.perform(payment(INPUT.replace("ORDER-42", "ORDER-43")))
                .andExpect(status().isConflict());
    }

    @Test
    void keyIsRequiredAndMustBeUnambiguous() throws Exception {
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(INPUT))
                .andExpect(status().isBadRequest());
        mvc.perform(payment(INPUT).header(HEADER, "second-key"))
                .andExpect(status().isBadRequest());
        for (String key : new String[]{"", "a b", "a,b", "k".repeat(129)}) {
            mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                            .header(HEADER, key).content(INPUT))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(ledger);
    }

    @Test
    void rejectsInvalidOrAmbiguousAmounts() throws Exception {
        for (String amount : new String[]{"0", "-1", "null", "true", "1.5", "1e2",
                "\"100000\"", "9223372036854775808"}) {
            mvc.perform(payment(INPUT.replace("100000", amount)))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(ledger);
    }

    @Test
    void rejectsInvalidOrdersAndWrongBodyShape() throws Exception {
        for (String body : new String[]{"", "null", "{}", "[]", "{",
                "{\"orderId\":\"ORDER-42\"}", "{\"amountPaise\":100000}",
                INPUT.replace("\"ORDER-42\"", "1"), INPUT.replace("ORDER-42", "  "),
                INPUT.replace("}", ",\"currency\":\"USD\"}")}) {
            mvc.perform(payment(body)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(ledger);
    }

    @Test
    void rejectsDuplicateJsonFieldsAndTrailingObjects() throws Exception {
        mvc.perform(payment(INPUT.replace("}", ",\"amountPaise\":10}")))
                .andExpect(status().isBadRequest());
        mvc.perform(payment(INPUT + INPUT)).andExpect(status().isBadRequest());
        verifyNoInteractions(ledger);
    }

    @Test
    void boundsBodySizeBeforeCharging() throws Exception {
        mvc.perform(payment(INPUT + " ".repeat(4096))).andExpect(status().is(413));
        verifyNoInteractions(ledger);
    }

    @Test
    void requiresPostAndJson() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isMethodNotAllowed());
        mvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).header(HEADER, KEY).content(INPUT))
                .andExpect(status().isUnsupportedMediaType());
        verifyNoInteractions(ledger);
    }

    @Test
    void missingReceiptIsNotReportedAsSuccess() throws Exception {
        when(ledger.insertIfAbsent(KEY, "ORDER-42", 100_000L)).thenReturn(0);
        when(ledger.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        mvc.perform(payment(INPUT)).andExpect(status().isServiceUnavailable());
        verify(ledger).insertIfAbsent(KEY, "ORDER-42", 100_000L);
    }
}
