package dev.adivex.tournament;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/tournaments")
public class PaymentTournamentController {

    private final TournamentService tournamentService;

    public PaymentTournamentController(
            TournamentService tournamentService) {

        this.tournamentService = tournamentService;
    }

    @GetMapping("/payments")
    public TournamentReport runTournament(

            @RequestParam("orders")
            int orders,

            @RequestParam("failureRatePercent")
            int failureRatePercent,

            @RequestParam("scenario")
            TournamentConfig.Scenario scenario,

            @RequestParam("seed")
            long seed) {

        TournamentConfig config;

        try {

            config = new TournamentConfig(
                    orders,
                    failureRatePercent,
                    scenario,
                    seed);

        } catch (IllegalArgumentException exception) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage());
        }

        return tournamentService.run(config);
    }
}