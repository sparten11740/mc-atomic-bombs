package dev.atomicbombs.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ForwardTimeTest {
    private static final Object LEVEL = new Object();

    @Test
    void followsATimeThatRunsForward() {
        ForwardTime time = new ForwardTime();
        assertEquals(100, time.ticks(LEVEL, 100));
        assertEquals(101, time.ticks(LEVEL, 101));
        assertEquals(101.5, time.time(LEVEL, 101.5));
    }

    @Test
    void waitsWhenTheTimeIsSetBackUntilItCatchesUp() {
        ForwardTime time = new ForwardTime();
        time.ticks(LEVEL, 140);
        // The server, 40 ticks behind, sets the client's time back.
        assertEquals(140, time.ticks(LEVEL, 100));
        assertEquals(140, time.ticks(LEVEL, 139));
        assertEquals(141, time.ticks(LEVEL, 141));
    }

    @Test
    void neverGivesATickAheadOfALaterTime() {
        ForwardTime time = new ForwardTime();
        time.time(LEVEL, 140.75);
        long started = time.ticks(LEVEL, 100);
        assertTrue(time.time(LEVEL, 100.25) >= started);
        assertEquals(140.75, time.time(LEVEL, 120.5));
    }

    @Test
    void startsAfreshForAnotherLevel() {
        ForwardTime time = new ForwardTime();
        time.ticks(LEVEL, 5000);
        assertEquals(20, time.ticks(new Object(), 20));
    }
}
