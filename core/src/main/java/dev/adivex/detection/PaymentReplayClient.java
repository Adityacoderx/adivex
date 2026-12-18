package dev.adivex.detection;

import java.net.SocketTimeoutException;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Component
public class PaymentReplayClient {

    private final RestClient client;

    private static final Set<String> ALLOWED_STRATEGIES =
            Set.of(
                    "BASELINE",
                    "RETRY_ONCE",
                    "IDEMPOTENT_RETRY"
            );

    public PaymentReplayClient(
            @Value("${adivex.replay.url:http://127.0.0.1:8081}")
            String url,

            @Value("${adivex.replay.connect-ms:2000}")
            int connectMs,

            @Value("${adivex.replay.read-ms:5000}")
            int readMs) {

        if (connectMs <= 0 || readMs <= 0) {
            throw new IllegalArgumentException(
                    "Replay timeouts must be positive");
        }

        var factory = new SimpleClientHttpRequestFactory();

        factory.setConnectTimeout(connectMs);
        factory.setReadTimeout(readMs);

        this.client = RestClient.builder()
                .baseUrl(url)
                .requestFactory(factory)
                .build();
    }

    public PaymentMetrics fetchMetrics(String strategy) {

        if (strategy == null ||
                !ALLOWED_STRATEGIES.contains(strategy)) {

            throw new IllegalArgumentException("Invalid strategy");
        }

        PaymentMetrics metrics;

        try {
            metrics = client.get()
                    .uri("/replay/{strategy}", strategy)
                    .retrieve()
                    .body(PaymentMetrics.class);

        } catch (ResourceAccessException ex) {

            HttpStatus status =
                    ex.getMostSpecificCause() instanceof SocketTimeoutException
                            ? HttpStatus.GATEWAY_TIMEOUT
                            : HttpStatus.SERVICE_UNAVAILABLE;

            throw new ResponseStatusException(
                    status,
                    "Replay service unavailable",
                    ex);

        } catch (RestClientException ex) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Invalid replay response",
                    ex);
        }

        if (metrics == null ||
                !strategy.equals(metrics.strategy())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Invalid replay response");
        }

        return metrics;
    }
}