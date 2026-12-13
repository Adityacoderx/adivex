package dev.adivex;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CoreTest {
    @Test void rejectDuplicateEvenWhenTotalsMatch() {
        assertFalse(new CoreApp.Result("test",100,100,100,1,1).passes());
    }
    @Test void rejectLostResponse() {
        assertFalse(new CoreApp.Result("test",100,80,100,0,0).passes());
    }
    @Test void acceptCompleteRun() {
        assertTrue(new CoreApp.Result("test",100,100,100,0,0).passes());
    }
}
