package dev.adivex.detection;

import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class PaymentReplayClient {

    private final RestClient client =
            RestClient.create("http://127.0.0.1:8081");

    private static final Set<String> ALLOWED_STRATEGIES =
            Set.of(
                    "BASELINE",
                    "RETRY_ONCE",
                    "IDEMPOTENT_RETRY"
            );

    public PaymentMetrics fetchMetrics(String strategy) {

        if (strategy == null || !ALLOWED_STRATEGIES.contains(strategy)) {
            throw new IllegalArgumentException("Invalid strategy");
        }

        PaymentMetrics metrics = client.get()
                .uri("/replay/{strategy}", strategy)
                .retrieve()
                .body(PaymentMetrics.class);

        if (metrics == null || !strategy.equals(metrics.strategy())) {
            throw new IllegalStateException("Invalid replay response");
        }

        return metrics;
    }
}