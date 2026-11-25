package dev.atomicbombs.client;

import dev.atomicbombs.util.ClientClock;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * The level the client is in, for the effects that belong to one level. When the player leaves it, for another
 * dimension, another world or the title screen, every effect registered here drops what it held, so none of them
 * keeps an old level alive or carries its state into the next one. Checked on every read and every client tick.
 */
public final class ClientLevels {
    /** What each effect does to drop its state. */
    private static final List<Runnable> RESETS = new ArrayList<>();
    /** The level last seen, held weakly so it is not kept alive here. */
    private static WeakReference<ClientLevel> seen = new WeakReference<>(null);

    private ClientLevels() {
    }

    /** Has an effect drop its state whenever the level changes. */
    public static void onChange(Runnable reset) {
        RESETS.add(reset);
    }

    /** The client's level, or null; every effect is reset first if it is not the level they were for. */
    @Nullable
    public static ClientLevel current() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != seen.get()) {
            seen = new WeakReference<>(level);
            for (Runnable reset : RESETS) {
                reset.run();
            }
        }
        return level;
    }

    /** A level's game time into the frame being drawn, for hooks the game does not hand the partial tick. */
    public static double frameTime(ClientLevel level) {
        return ClientClock.time(level, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
    }
}
