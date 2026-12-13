package dev.adivex;

import org.junit.jupiter.api.Test;
import static dev.adivex.Replay.Strategy.*;
import static org.junit.jupiter.api.Assertions.*;

class ReplayTest {
    @Test void commitsBeforeTimeout() {
        assertEquals(new Replay.Result(BASELINE,100,80,100,0,0), Replay.run(BASELINE));
    }
    @Test void blindRetryDuplicatesCharges() {
        assertEquals(new Replay.Result(RETRY_ONCE,100,100,120,20,0), Replay.run(RETRY_ONCE));
    }
    @Test void replayResetsState() {
        for (int i = 0; i < 2; i++)
            assertEquals(new Replay.Result(IDEMPOTENT_RETRY,100,100,100,0,0), Replay.run(IDEMPOTENT_RETRY));
    }
}
