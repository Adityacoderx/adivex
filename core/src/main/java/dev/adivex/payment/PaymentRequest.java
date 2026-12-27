package dev.adivex.payment;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

record PaymentRequest(String orderId, long amountPaise) {

    // Never round a fraction or coerce a quoted amount into a charge.
    static PaymentRequest from(JsonNode body) {
        if (body == null || !body.isObject() || body.size() != 2
                || !body.path("orderId").isTextual()
                || !body.path("amountPaise").isIntegralNumber()
                || !body.path("amountPaise").canConvertToLong()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Provide only a string orderId and an integer amountPaise.");
        }
        return new PaymentRequest(body.get("orderId").textValue(),
                body.get("amountPaise").longValue());
    }
}
