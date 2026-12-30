package dev.adivex.alerting;

import com.fasterxml.jackson.databind.JsonNode;
import dev.adivex.incident.FailureType;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class AlertmanagerPayload {

    private record Rule(String severity, FailureType failure) {}

    private static final Map<String, Rule> RULES = Map.of(
            "AdivexDuplicateCharges", new Rule("critical", FailureType.DUPLICATE_PAYMENT),
            "AdivexMissingCharges", new Rule("critical", FailureType.MISSING_PAYMENT),
            "AdivexPaymentTimeout", new Rule("warning", FailureType.PAYMENT_TIMEOUT),
            "AdivexCoreUnavailable", new Rule("critical", null));

    private AlertmanagerPayload() {}

    static List<AlertEvent> parse(JsonNode body) {
        require(body != null && body.isObject());
        require("4".equals(body.path("version").textValue()));
        require("adivex-local".equals(body.path("receiver").textValue()));
        var truncated = body.path("truncatedAlerts");
        require(truncated.isIntegralNumber() && truncated.canConvertToInt() && truncated.intValue() == 0);
        var alerts = body.path("alerts");
        require(alerts.isArray() && !alerts.isEmpty() && alerts.size() <= 64);

        var events = new ArrayList<AlertEvent>();
        boolean firing = false;
        for (var alert : alerts) {
            AlertEvent event = parseAlert(alert);
            events.add(event);
            firing |= "firing".equals(event.status());
        }
        require((firing ? "firing" : "resolved").equals(body.path("status").textValue()));
        return List.copyOf(events);
    }

    private static AlertEvent parseAlert(JsonNode alert) {
        var labels = alert.path("labels");
        require("adivex-core".equals(labels.path("job").textValue()));
        String name = labels.path("alertname").textValue();
        Rule rule = name == null ? null : RULES.get(name);
        require(rule != null && rule.severity().equals(labels.path("severity").textValue()));
        if (rule.failure() != null) {
            require(rule.failure().name().toLowerCase(Locale.ROOT)
                    .equals(labels.path("failure_type").textValue()));
        } else {
            require(!labels.has("failure_type"));
        }

        String fingerprint = alert.path("fingerprint").textValue();
        require(fingerprint != null && fingerprint.matches("[0-9a-f]{16}"));
        String status = alert.path("status").textValue();
        require("resolved".equals(status) || "firing".equals(status));
        Instant start = timestamp(alert.path("startsAt"));
        // A firing alert can have a placeholder end time. It is not a resolution.
        Instant end = null;
        if ("resolved".equals(status)) {
            end = timestamp(alert.path("endsAt"));
            require(!end.isBefore(start));
        }
        return new AlertEvent(fingerprint, name, rule.severity(), status, start, end, rule.failure());
    }

    private static Instant timestamp(JsonNode node) {
        require(node.isTextual());
        try {
            Instant value = Instant.parse(node.textValue()).truncatedTo(ChronoUnit.MICROS);
            require(!value.isBefore(Instant.EPOCH) && value.isBefore(Instant.parse("9999-12-31T23:59:59Z")));
            return value;
        } catch (DateTimeParseException ex) {
            throw invalid();
        }
    }

    private static void require(boolean valid) {
        if (!valid) throw invalid();
    }

    static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid ADIVEX alert notification");
    }
}
