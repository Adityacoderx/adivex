package dev.adivex;

import java.util.HashSet;

public class Replay {
    public enum Strategy { BASELINE, RETRY_ONCE, IDEMPOTENT_RETRY }
    public record Result(Strategy strategy, int orders, int acknowledged, int charges,
                         int duplicates, int missing) {}

    public static Result run(Strategy strategy) {
        var ledger = new HashSet<Integer>();
        int acknowledged = 0, charges = 0;
        int orders = 100;
        for (int order = 1; order <= orders; order++) {
            // The first charge commits before the response can be lost.
            ledger.add(order);
            charges++;
            boolean lostResponse = order % 5 == 0;
            if (lostResponse) {
                if (strategy == Strategy.BASELINE) continue;
                // Reuse the same order ID to look up the committed transaction.
                if (strategy == Strategy.RETRY_ONCE || ledger.add(order)) charges++;
            }
            acknowledged++;
        }
        return new Result(strategy, orders, acknowledged, charges,
                          charges - ledger.size(), orders - ledger.size());
    }

    public static void main(String[] args) {
        for (var strategy : Strategy.values()) System.out.println(run(strategy));
    }
}
