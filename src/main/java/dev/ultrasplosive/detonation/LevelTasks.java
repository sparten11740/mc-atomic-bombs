package dev.ultrasplosive.detonation;

import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * One kind of long-running blast work (craters, fires, clouds, ...), kept per level. Every instance is ticked by
 * one shared level-tick listener and dropped with its level, so a subsystem only declares its tasks and how many
 * may run at once.
 */
public final class LevelTasks<T extends LevelTasks.Task> {
    /** A piece of work that runs over many ticks. */
    public interface Task {
        /** Advances one tick; returns true once the task is finished and can be dropped. */
        boolean tick(ServerLevel level);
    }

    /** Copy-on-write: a subsystem's class may first load (and register) while the others are being ticked. */
    private static final List<LevelTasks<?>> ALL = new CopyOnWriteArrayList<>();
    private final Map<ServerLevel, ArrayDeque<T>> active = new IdentityHashMap<>();
    private final int maxActive;
    private final boolean oneAtATime;

    private LevelTasks(int maxActive, boolean oneAtATime) {
        this.maxActive = maxActive;
        this.oneAtATime = oneAtATime;
        ALL.add(this);
    }

    /** Tasks that all run side by side; further ones are refused while maxActive are running in a level. */
    public static <T extends Task> LevelTasks<T> concurrent(int maxActive) {
        return new LevelTasks<>(maxActive, false);
    }

    /** Tasks that run one at a time in the order they were added, each starting once the one before it is done. */
    public static <T extends Task> LevelTasks<T> queued() {
        return new LevelTasks<>(Integer.MAX_VALUE, true);
    }

    /** Starts (or queues) a task; false when the level is already running as many as allowed. */
    public boolean add(ServerLevel level, T task) {
        ArrayDeque<T> tasks = active.computeIfAbsent(level, ignored -> new ArrayDeque<>());
        if (tasks.size() >= maxActive) {
            return false;
        }
        tasks.add(task);
        return true;
    }

    /** The level's tasks, in order; empty when there are none. Read-only by convention. */
    public Iterable<T> in(ServerLevel level) {
        ArrayDeque<T> tasks = active.get(level);
        return tasks != null ? tasks : List.of();
    }

    public int count(ServerLevel level) {
        ArrayDeque<T> tasks = active.get(level);
        return tasks != null ? tasks.size() : 0;
    }

    private void tick(ServerLevel level) {
        ArrayDeque<T> tasks = active.get(level);
        if (tasks == null) {
            return;
        }
        if (oneAtATime) {
            if (tasks.peek().tick(level)) {
                tasks.poll();
            }
        } else {
            tasks.removeIf(task -> task.tick(level));
        }
        if (tasks.isEmpty()) {
            active.remove(level);
        }
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            for (LevelTasks<?> tasks : ALL) {
                tasks.tick(level);
            }
        }
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            for (LevelTasks<?> tasks : ALL) {
                tasks.active.remove(level);
            }
        }
    }
}
