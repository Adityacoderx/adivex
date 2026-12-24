package dev.adivex.tournament;

import dev.adivex.detection.PaymentMetrics;
import dev.adivex.detection.PaymentReplayClient;

import java.util.List;

import org.springframework.stereotype.Service;

@Service
public class TournamentService {

    private final PaymentReplayClient replayClient;
    private final TournamentEngine tournamentEngine;

    public TournamentService(
            PaymentReplayClient replayClient,
            TournamentEngine tournamentEngine) {

        this.replayClient = replayClient;
        this.tournamentEngine = tournamentEngine;
    }

    public TournamentReport run(TournamentConfig config) {

        List<PaymentMetrics> runs =
                TournamentEngine.STRATEGIES.stream()
                        .map(strategy ->
                                replayClient.fetchSimulation(
                                        strategy, config))
                        .toList();

        return tournamentEngine.evaluate(config, runs);
    }
}