package dev.adivex.tournament;

import dev.adivex.detection.PaymentMetrics;
import dev.adivex.detection.PaymentReplayClient;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(PaymentTournamentController.class)
@Import({TournamentService.class, TournamentEngine.class})
class PaymentTournamentControllerTest {

    private static final String URL =
            "/api/tournaments/payments";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private PaymentReplayClient replayClient;

    private MockHttpServletRequestBuilder request(String rate) {

        return get(URL)
                .param("orders", "2000")
                .param("failureRatePercent", rate)
                .param("scenario", "RESPONSE_LOST_AFTER_CHARGE")
                .param("seed", "42");
    }

    @Test
    void shouldReturnVerifiedFix() throws Exception {

        TournamentConfig config = new TournamentConfig(
                2000,
                15,
                TournamentConfig.Scenario.RESPONSE_LOST_AFTER_CHARGE,
                42L);

        when(replayClient.fetchSimulation("BASELINE", config))
                .thenReturn(new PaymentMetrics(
                        "BASELINE", 2000, 1700, 2000, 0, 0));

        when(replayClient.fetchSimulation("RETRY_ONCE", config))
                .thenReturn(new PaymentMetrics(
                        "RETRY_ONCE", 2000, 2000, 2300, 300, 0));

        when(replayClient.fetchSimulation("IDEMPOTENT_RETRY", config))
                .thenReturn(new PaymentMetrics(
                        "IDEMPOTENT_RETRY", 2000, 2000, 2000, 0, 0));

        mvc.perform(request("15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome")
                        .value("VERIFIED_FIX"))
                .andExpect(jsonPath("$.recommendedStrategy")
                        .value("IDEMPOTENT_RETRY"))
                .andExpect(jsonPath("$.evaluations.length()")
                        .value(3))
                .andExpect(jsonPath("$.evaluations[0].passed")
                        .value(false))
                .andExpect(jsonPath("$.evaluations[1].passed")
                        .value(false))
                .andExpect(jsonPath("$.evaluations[2].passed")
                        .value(true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "101", "abc"})
    void shouldRejectInvalidFailureRate(String rate)
            throws Exception {

        mvc.perform(request(rate))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(replayClient);
    }

    @Test
    void shouldRejectMissingSeed() throws Exception {

        mvc.perform(get(URL)
                .param("orders", "2000")
                .param("failureRatePercent", "15")
                .param("scenario", "RESPONSE_LOST_AFTER_CHARGE"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(replayClient);
    }

    @ParameterizedTest
    @ValueSource(ints = {502, 503, 504})
    void shouldPropagateUpstreamErrors(int code)
            throws Exception {

        when(replayClient.fetchSimulation(anyString(), any()))
                .thenThrow(new ResponseStatusException(
                        HttpStatus.valueOf(code)));

        mvc.perform(request("15"))
                .andExpect(status().is(code));
    }
}