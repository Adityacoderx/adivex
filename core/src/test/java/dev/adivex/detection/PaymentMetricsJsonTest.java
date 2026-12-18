package dev.adivex.detection;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PaymentMetricsJsonTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private ObjectNode sample() {
        return mapper.createObjectNode()
                .put("strategy", "RETRY_ONCE")
                .put("orders", 100)
                .put("acknowledged", 100)
                .put("charges", 100)
                .put("duplicates", 0)
                .put("missing", 0);
    }

    private PaymentMetrics parse(ObjectNode json)
            throws JsonProcessingException {

        return mapper.readValue(
                json.toString(),
                PaymentMetrics.class);
    }

    @Test
    void distinguishesZeroAcknowledgementsFromAbsentData()
            throws Exception {

        assertEquals(0,
                parse(sample().put("acknowledged", 0))
                        .acknowledged());

        for (String key : List.of(
                "orders",
                "acknowledged",
                "charges",
                "duplicates",
                "missing")) {

            ObjectNode incomplete = sample();
            incomplete.remove(key);

            assertThrows(JsonProcessingException.class,
                    () -> parse(incomplete));

            assertThrows(JsonProcessingException.class,
                    () -> parse(sample().putNull(key)));
        }
    }

    @Test
    void rejectsLossyConversions() {

        assertThrows(JsonProcessingException.class,
                () -> parse(sample().put("duplicates", 0.9)));

        assertThrows(JsonProcessingException.class,
                () -> parse(sample().put("missing", "0")));

        assertThrows(JsonProcessingException.class,
                () -> parse(sample().put("orders", 2147483648L)));
    }

    @Test
    void rejectsExtraChargesWithNoOriginalPayment() {

        assertThrows(IllegalArgumentException.class,
                () -> new PaymentMetrics(
                        "CUSTOM", 100, 0, 5, 5, 100));
    }
}