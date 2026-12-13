package dev.adivex;

import java.util.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;

@SpringBootApplication
@RestController
public class CoreApp {
    public static void main(String[] args) {
        SpringApplication.run(CoreApp.class, args);
    }

    record Result(String strategy, int orders, int acknowledged, int charges,
                  int duplicates, int missing) {
        boolean passes() {
            return orders == 100 && acknowledged == orders && charges == orders
                    && duplicates == 0 && missing == 0;
        }
    }
    record Report(List<Result> runs, String recommendation) {}

    private final RestClient demo = RestClient.create("http://127.0.0.1:8081");

    @GetMapping("/tournament")
    public Report compare() {
        List<Result> runs = new ArrayList<>();
        for (String strategy : List.of("BASELINE", "RETRY_ONCE", "IDEMPOTENT_RETRY")) {
            var run = demo.get().uri("/replay/{strategy}", strategy)
                    .retrieve().body(Result.class);
            if (run == null || !strategy.equals(run.strategy()))
                throw new IllegalStateException("Invalid replay result");
            runs.add(run);
        }
        String choice = runs.stream().skip(1).filter(Result::passes)
                .map(Result::strategy).findFirst().orElse("NONE");
        return new Report(runs, choice);
    }
}
