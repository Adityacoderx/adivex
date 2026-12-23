package dev.adivex.simulation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(SimulationController.class)
class SimulationControllerTest {

    private static final String URL =
            "/api/simulations/{strategy}";

    @Autowired
    private MockMvc mvc;

    @Test
    void shouldReturnValidSimulation() throws Exception {

        mvc.perform(get(URL, "RETRY_ONCE")
                .param("orders", "1000")
                .param("failureRatePercent", "20")
                .param("scenario", "RESPONSE_LOST_AFTER_CHARGE")
                .param("seed", "42"))

                .andExpect(status().isOk())
                .andExpect(jsonPath("$.strategy").value("RETRY_ONCE"))
                .andExpect(jsonPath("$.orders").value(1000))
                .andExpect(jsonPath("$.acknowledged").value(1000))
                .andExpect(jsonPath("$.charges").value(1200))
                .andExpect(jsonPath("$.duplicates").value(200))
                .andExpect(jsonPath("$.missing").value(0));
    }

    @ParameterizedTest
    @CsvSource({
        "BASELINE, 0, 20, RESPONSE_LOST_AFTER_CHARGE, 42",
        "BASELINE, 100001, 20, RESPONSE_LOST_AFTER_CHARGE, 42",
        "BASELINE, 100, -1, RESPONSE_LOST_AFTER_CHARGE, 42",
        "BASELINE, 100, 101, RESPONSE_LOST_AFTER_CHARGE, 42",
        "BASELINE, 100, 20, NONE, 42",
        "UNKNOWN, 100, 0, NONE, 42",
        "BASELINE, 100, 20, INVALID, 42",
        "BASELINE, 100, 0, NONE, abc"
    })
    void shouldRejectInvalidRequests(
            String strategy,
            String orders,
            String failureRate,
            String scenario,
            String seed) throws Exception {

        mvc.perform(get(URL, strategy)
                .param("orders", orders)
                .param("failureRatePercent", failureRate)
                .param("scenario", scenario)
                .param("seed", seed))

                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldRejectMissingSeed() throws Exception {

        mvc.perform(get(URL, "BASELINE")
                .param("orders", "100")
                .param("failureRatePercent", "0")
                .param("scenario", "NONE"))

                .andExpect(status().isBadRequest());
    }
}