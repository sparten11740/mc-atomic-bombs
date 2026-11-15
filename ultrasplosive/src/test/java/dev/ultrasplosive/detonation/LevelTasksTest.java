package dev.ultrasplosive.detonation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LevelTasksTest {
    /** LevelTasks only keys its tasks on the level and hands it to them, so no real level is needed. */
    private static final ServerLevel LEVEL = null;

    /** A task that runs an action on every tick and is done after a set number of them. */
    private static final class Probe implements LevelTasks.Task {
        private final int lifetime;
        private final Runnable onTick;
        private int ticks;

        Probe(int lifetime, Runnable onTick) {
            this.lifetime = lifetime;
            this.onTick = onTick;
        }

        @Override
        public boolean tick(ServerLevel level) {
            ticks++;
            onTick.run();
            return ticks >= lifetime;
        }
    }

    /** Every list ever made is ticked, so drop what a test leaves behind before the next one ticks it. */
    @AfterEach
    void dropLeftoverTasks() {
        LevelTasks.onLevelUnload(LEVEL);
    }

    @Test
    void aTaskFinishingAfterAnotherMayAddToItsOwnList() {
        // Sundial's crash: Gnomon's roar reaches a player on the tick Sundial goes off, and Sundial then schedules the
        // quake in the same list.
        LevelTasks<Probe> tasks = LevelTasks.concurrent(Integer.MAX_VALUE);
        Probe quake = new Probe(1, () -> { });
        tasks.add(LEVEL, new Probe(1, () -> { }));
        tasks.add(LEVEL, new Probe(1, () -> tasks.add(LEVEL, quake)));

        LevelTasks.onLevelTick(LEVEL);
        assertEquals(0, quake.ticks, "a task added mid-tick first ticks on the next tick");
        assertEquals(1, tasks.count(LEVEL));

        LevelTasks.onLevelTick(LEVEL);
        assertEquals(1, quake.ticks);
        assertEquals(0, tasks.count(LEVEL));
    }

    @Test
    void theTickingTaskCountsTowardsMaxActive() {
        LevelTasks<Probe> tasks = LevelTasks.concurrent(1);
        boolean[] accepted = {true};
        tasks.add(LEVEL, new Probe(1, () -> accepted[0] = tasks.add(LEVEL, new Probe(1, () -> { }))));

        LevelTasks.onLevelTick(LEVEL);
        assertFalse(accepted[0]);
        assertEquals(0, tasks.count(LEVEL));
    }
}
