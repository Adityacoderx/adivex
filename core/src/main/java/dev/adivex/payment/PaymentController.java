package dev.adivex.payment;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;

@RestController
public class PaymentController {

    private static final int MAX_BODY_BYTES = 4096;
    private final PaymentIdempotencyService payments;
    private final ObjectReader reader;

    public PaymentController(PaymentIdempotencyService payments, ObjectMapper mapper) {
        this.payments = payments;
        // Keep strict parsing local to this endpoint.
        this.reader = mapper.readerFor(JsonNode.class)
                .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    @PostMapping(path = "/api/payments", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PaymentReceipt> charge(
            @RequestHeader HttpHeaders headers, InputStream body) {
        var keys = headers.get("Idempotency-Key");
        // Intermediaries can combine repeated header fields into one comma-separated value.
        if (keys == null || keys.size() != 1 || keys.getFirst().contains(",")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Send one Idempotency-Key header without commas.");
        }

        var request = readRequest(body);
        var result = payments.charge(keys.getFirst(), request.orderId(), request.amountPaise());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .cacheControl(CacheControl.noStore())
                .header("Idempotency-Replayed", Boolean.toString(!result.created()))
                .body(result.receipt());
    }

    private PaymentRequest readRequest(InputStream body) {
        try {
            byte[] bytes = body.readNBytes(MAX_BODY_BYTES + 1);
            if (bytes.length > MAX_BODY_BYTES) {
                throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                        "Payment body exceeds 4096 bytes.");
            }
            return PaymentRequest.from(reader.readValue(bytes));
        } catch (IOException invalidBody) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Send a single valid JSON payment object.");
        }
    }
}
