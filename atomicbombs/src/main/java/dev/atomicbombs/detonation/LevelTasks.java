package dev.atomicbombs.detonation;

import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.server.level.ServerLevel;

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

        /**
         * Whether the task cannot make progress right now (its area is unloaded, say). A queued task that is waiting
         * is not ticked and lets the ones behind it run, rather than holding up the whole queue. Asked every tick of each
         * queued task up to the one that runs, that one included, so a task may also keep its area loaded here.
         */
        default boolean waiting(ServerLevel level) {
            return false;
        }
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

    /**
     * Tasks that run one at a time in the order they were added, each starting once the one before it is done, or
     * stepping in while that one is waiting.
     */
    public static <T extends Task> LevelTasks<T> queued() {
        return new LevelTasks<>(Integer.MAX_VALUE, true);
    }

    /**
     * Starts (or queues) a task; false when the level is already running as many as allowed. A task may add to its own
     * list while it ticks: what it adds first ticks on the next level tick.
     */
    public boolean add(ServerLevel level, T task) {
        ArrayDeque<T> tasks = active.computeIfAbsent(level, ignored -> new ArrayDeque<>());
        if (tasks.size() >= maxActive) {
            return false;
        }
        tasks.add(task);
        return true;
    }

    /**
     * The level's tasks, empty when there are none; read-only by convention. Queued tasks come in the order they will
     * run; concurrent ones in the order they were added, except that one added while its list ticks lands among those
     * still running.
     */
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
            // The first task that is not waiting runs. It ticks once the search is over and is dropped afterwards, not
            // through an iterator, as it may add to this queue while it ticks.
            T running = null;
            for (T task : tasks) {
                if (!task.waiting(level)) {
                    running = task;
                    break;
                }
            }
            if (running != null && running.tick(level)) {
                tasks.remove(running);
            }
        } else {
            // A task may add others to its own list while it ticks (Sundial's second blast schedules the quake), which
            // removeIf would reject; so tick just the tasks there now, putting each one still running back at the end
            // behind anything added meanwhile. A task stays in the list while it ticks, so maxActive still holds.
            for (int count = tasks.size(); count > 0; count--) {
                T task = tasks.peek();
                boolean done = task.tick(level);
                tasks.poll();
                if (!done) {
                    tasks.add(task);
                }
            }
        }
        if (tasks.isEmpty()) {
            active.remove(level);
        }
    }

    public static void onLevelTick(ServerLevel level) {
        for (LevelTasks<?> tasks : ALL) {
            tasks.tick(level);
        }
    }

    public static void onLevelUnload(ServerLevel level) {
        for (LevelTasks<?> tasks : ALL) {
            tasks.active.remove(level);
        }
    }
}
