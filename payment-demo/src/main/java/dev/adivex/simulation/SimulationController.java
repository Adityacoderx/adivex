package dev.adivex.simulation;

import dev.adivex.Replay;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/simulations")
public class SimulationController {

    @GetMapping("/{strategy}")
    public Replay.Result simulate(

            @PathVariable("strategy")
            Replay.Strategy strategy,

            @RequestParam("orders")
            int orders,

            @RequestParam("failureRatePercent")
            int failureRatePercent,

            @RequestParam("scenario")
            FailureScenario scenario,

            @RequestParam("seed")
            long seed) {

        SimulationConfig config;

        try {

            config = new SimulationConfig(
                    orders,
                    failureRatePercent,
                    scenario,
                    seed);

        } catch (IllegalArgumentException exception) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage());
        }

        return Replay.run(strategy, config);
    }
}