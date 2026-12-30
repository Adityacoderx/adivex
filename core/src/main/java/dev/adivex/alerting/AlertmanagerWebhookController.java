package dev.adivex.alerting;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
@Profile("observability")
@ConditionalOnProperty(name = "adivex.alertmanager.enabled", havingValue = "true")
public class AlertmanagerWebhookController {

    private static final int MAX_BYTES = 128 * 1024;
    private final ObjectReader reader;
    private final AlertEventStore store;
    private final byte[] authorization;

    public AlertmanagerWebhookController(
            ObjectMapper mapper,
            AlertEventStore store,
            @Value("${adivex.alertmanager.token:}") String token) {
        if (!token.matches("[0-9a-fA-F]{64}")) {
            throw new IllegalStateException("Provide a 64-character hex Alertmanager token");
        }
        this.authorization = ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
        this.reader = mapper.readerFor(JsonNode.class)
                .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        this.store = store;
    }

    public record Receipt(int received, int inserted, int duplicates) {}

    @PostMapping(path = "/api/webhooks/alertmanager", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Receipt receive(HttpServletRequest request) throws IOException {
        var headers = request.getHeaders(HttpHeaders.AUTHORIZATION);
        if (!headers.hasMoreElements()
                || !MessageDigest.isEqual(authorization, headers.nextElement().getBytes(StandardCharsets.UTF_8))
                || headers.hasMoreElements()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unauthorized webhook");
        }

        byte[] input = request.getInputStream().readNBytes(MAX_BYTES + 1);
        if (input.length > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Alert batch is too large");
        }

        JsonNode body;
        try {
            body = reader.readValue(input);
        } catch (JsonProcessingException ex) {
            throw AlertmanagerPayload.invalid();
        }
        var events = AlertmanagerPayload.parse(body);
        int added = store.append(events);
        return new Receipt(events.size(), added, events.size() - added);
    }
}
