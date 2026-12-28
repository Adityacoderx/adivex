package dev.adivex.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.EnumMap;
import java.util.Locale;

/**
 * Counts the synchronous payment API's HTTP outcomes, not committed ledger rows.
 * Keys, order IDs, amounts, URIs and exception messages never become tags.
 */
@Component
@Profile("observability")
public final class PaymentRequestMetricsFilter extends OncePerRequestFilter {

    static final String METER = "adivex.payment.requests";

    private enum Result {
        CREATED, REPLAYED, CONFLICT, REJECTED, ERROR, OTHER
    }

    private final EnumMap<Result, Counter> counters = new EnumMap<>(Result.class);

    public PaymentRequestMetricsFilter(MeterRegistry registry) {
        // Register all six series once, so even zero counts are visible.
        for (Result result : Result.values()) {
            counters.put(result, Counter.builder(METER)
                    .description("HTTP outcomes of simulated POST /api/payments requests")
                    .tag("result", result.name().toLowerCase(Locale.ROOT))
                    .register(registry));
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod())
                || !request.getRequestURI().equals(request.getContextPath() + "/api/payments");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        // Escaping exceptions may leave the servlet response at its default status of 200.
        Result result = Result.ERROR;
        try {
            chain.doFilter(request, response);
            result = classify(response);
        } finally {
            counters.get(result).increment();
        }
    }

    private static Result classify(HttpServletResponse response) {
        int status = response.getStatus();
        String replay = response.getHeader("Idempotency-Replayed");
        if (status == 201 && "false".equalsIgnoreCase(replay)) return Result.CREATED;
        if (status == 200 && "true".equalsIgnoreCase(replay)) return Result.REPLAYED;
        if (status == 409) return Result.CONFLICT;
        if (status >= 400 && status < 500) return Result.REJECTED;
        if (status >= 500 && status < 600) return Result.ERROR;
        return Result.OTHER;
    }
}
