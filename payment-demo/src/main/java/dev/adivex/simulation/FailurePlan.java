package dev.adivex.simulation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

public final class FailurePlan {

    private final SimulationConfig config;
    private final Set<Integer> affectedOrders;

    public FailurePlan(SimulationConfig config) {

        this.config = Objects.requireNonNull(
                config, "Simulation config is required");

        List<Integer> orderIds = new ArrayList<>(
                config.orders());

        for (int i = 1; i <= config.orders(); i++) {
            orderIds.add(i);
        }

        Collections.shuffle(
                orderIds,
                new Random(config.seed()));

        this.affectedOrders = Set.copyOf(
                orderIds.subList(0, config.failureCount()));
    }
    private FailurePlan(
        SimulationConfig config,
        Set<Integer> affectedOrders) {

    this.config = config;
    this.affectedOrders = Set.copyOf(affectedOrders);
}

public static FailurePlan defaultReplay() {

    SimulationConfig config = new SimulationConfig(
            100,
            20,
            FailureScenario.RESPONSE_LOST_AFTER_CHARGE,
            0L);

    Set<Integer> affectedOrders = new HashSet<>();

    for (int i = 5; i <= config.orders(); i += 5) {
        affectedOrders.add(i);
    }

    return new FailurePlan(config, affectedOrders);
}

    public FailureScenario scenarioFor(int orderId) {

        if (orderId < 1 || orderId > config.orders()) {
            throw new IllegalArgumentException(
                    "Invalid order ID");
        }

        if (affectedOrders.contains(orderId)) {
            return config.scenario();
        }

        return FailureScenario.NONE;
    }

    public int affectedOrderCount() {
        return affectedOrders.size();
    }

    public int orders() {
        return config.orders();
    }
}