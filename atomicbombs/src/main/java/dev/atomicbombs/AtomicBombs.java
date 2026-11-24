package dev.atomicbombs;

import com.mojang.logging.LogUtils;
import dev.atomicbombs.block.TntIgnition;
import dev.atomicbombs.detonation.BlastSavedData;
import dev.atomicbombs.detonation.LevelTasks;
import dev.atomicbombs.detonation.NuclearWinter;
import dev.atomicbombs.detonation.terrain.CraterDestruction;
import dev.atomicbombs.detonation.terrain.WorldRuin;
import dev.atomicbombs.radiation.FalloutGeiger;
import dev.atomicbombs.registry.ModBlockEntities;
import dev.atomicbombs.registry.ModBlocks;
import dev.atomicbombs.registry.ModEffects;
import dev.atomicbombs.registry.ModEntities;
import dev.atomicbombs.registry.ModItems;
import dev.atomicbombs.registry.ModParticles;
import dev.atomicbombs.registry.ModSounds;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;

/**
 * The mod, whichever loader runs it. The loader's entry point (platform.neoforge or platform.fabric) installs the
 * platform, calls {@link #init()} and then forwards each game event below as it happens; nothing here knows which
 * loader that is.
 */
public final class AtomicBombs {
    /** The mod's id and the namespace of everything it registers. */
    public static final String MOD_ID = "atomicbombs";
    private static final Logger LOGGER = LogUtils.getLogger();

    private AtomicBombs() {
    }

    /** An id in the mod's namespace. */
    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** Registers the mod's game objects; the loader's entry point calls this once, after installing the platform. */
    public static void init() {
        ModBlocks.register();
        ModItems.register();
        ModBlockEntities.register();
        ModSounds.register();
        ModParticles.register();
        ModEffects.register();
        ModEntities.register();
        LOGGER.info("Atomic Bombs loaded");
    }

    /** A chunk has loaded on the server: a crater that had to leave it for later, and Sundial's ruin, reach it now. */
    public static void onChunkLoad(ServerLevel level, LevelChunk chunk) {
        CraterDestruction.onChunkLoad(level, chunk.getPos());
        WorldRuin.onChunkLoad(level, chunk.getPos());
    }

    /** A server level has loaded: blast work saved with it picks up where it stopped. */
    public static void onLevelLoad(ServerLevel level) {
        BlastSavedData.onLevelLoad(level);
    }

    /** At the end of each server level tick. */
    public static void onLevelTick(ServerLevel level) {
        LevelTasks.onLevelTick(level);
        FalloutGeiger.onLevelTick(level);
    }

    /** A server level is unloading: its running tasks are dropped so they do not hold on to it. */
    public static void onLevelUnload(ServerLevel level) {
        LevelTasks.onLevelUnload(level);
    }

    /** Once an explosion has worked out what it hits, before it breaks anything. */
    public static void onExplosionDetonate(ServerLevel level, Explosion explosion) {
        TntIgnition.onDetonate(level, explosion);
    }

    /** A player has died: their fallout dose ends with them. */
    public static void onPlayerDeath(ServerPlayer player) {
        FalloutGeiger.onPlayerDeath(player);
    }

    /** A player has left the server: their fallout dose is forgotten. */
    public static void onPlayerLoggedOut(ServerPlayer player) {
        FalloutGeiger.onPlayerLoggedOut(player);
    }

    /** The server has stopped: state kept in static fields is cleared so it does not carry into the next world. */
    public static void onServerStopped() {
        FalloutGeiger.onServerStopped();
        NuclearWinter.onServerStopped();
    }
}
