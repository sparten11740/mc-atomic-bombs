package dev.atomicbombs.detonation;

import dev.atomicbombs.detonation.blast.BlastEffects;
import dev.atomicbombs.detonation.terrain.WorldRuin;
import dev.atomicbombs.network.BlastEffectsPayload;
import dev.atomicbombs.network.ShockFrontPayload;
import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.registry.ModSounds;
import dev.atomicbombs.util.Nbt;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Sundial going off: Gnomon's one gigaton, then a second later Sundial's ten. Around ground zero it is a Fat Man
 * blast nearly seventeen times the size (a crater 2,000 blocks across); beyond that, the whole dimension feels it. The
 * flash reaches every player at once, the ground shakes as the quake runs out to them, and the roar arrives at the
 * speed of sound, nearly a minute later ten thousand blocks out, with a wall of dust rolling over them
 * (ShockFrontClient).
 */
public final class SundialDetonation {
    /** As far as the siren carries; stopping it reaches as far. */
    public static final double SIREN_RANGE = ModSounds.SUNDIAL_SIREN_RANGE;
    /** The local blast: everything a Fat Man does at Sundial's yield, the longest fallout and the storm. */
    public static final NukeSettings BLAST =
        new NukeSettings(NukeSettings.SUNDIAL_YIELD, 1, true, true, NukeSettings.MAX_FALLOUT, true);
    /** Gnomon goes off first and sets off Sundial a second later. */
    public static final int SECONDARY_DELAY_TICKS = 20;
    /** Out to here the local blast's own flash and shake reach players (BlastEffects), and the quake shakes them at full strength. */
    public static final double LOCAL_REACH = BlastEffects.reach(BLAST);
    /** How fast the quake runs through the ground, in blocks per tick; SundialPanic throws what it passes at that pace. */
    public static final double QUAKE_BLOCKS_PER_TICK = 40.0;
    /** How far out the quake is still felt. */
    public static final double QUAKE_REACH = 12000.0;
    /** The strongest shake the quake gives a player beyond the local blast: below the strength that deafens. */
    public static final float QUAKE_MAX_INTENSITY = 0.55F;
    /** The weakest flash anyone in the dimension sees: the sky lights up wherever you are. */
    private static final float FAR_FLASH = 0.35F;
    /** Gnomon's shake right under it, before Sundial's quake. */
    private static final float GNOMON_JOLT = 0.6F;
    /**
     * Gnomon's flash relative to Sundial's: enough to light the sky. Nobody within GNOMON_BURST_VIEW of it gets one:
     * from there its fireball is the flash, and a white wash over the screen only hides it bursting out of the hull.
     */
    private static final float GNOMON_FLASH = 0.3F;
    private static final double GNOMON_BURST_VIEW = 160.0;
    private static final LevelTasks<Scheduled> SCHEDULED = LevelTasks.concurrent(Integer.MAX_VALUE);
    private static final LevelTasks<Secondary> SECONDARIES = LevelTasks.concurrent(Integer.MAX_VALUE);

    /** Something to do at a later game time. */
    private record Scheduled(long due, Consumer<ServerLevel> action) implements LevelTasks.Task {
        @Override
        public boolean tick(ServerLevel level) {
            if (level.getGameTime() < due) {
                return false;
            }
            action.accept(level);
            return true;
        }
    }

    /**
     * Sundial following Gnomon a second later. Unlike the sounds, it is saved with the level, so a server stopping in
     * that second still has it go off when it starts again.
     */
    private record Secondary(Vec3 center, long due) implements LevelTasks.Task {
        @Override
        public boolean tick(ServerLevel level) {
            if (level.getGameTime() < due) {
                return false;
            }
            secondary(level, center);
            return true;
        }
    }

    private SundialDetonation() {
    }

    /** How many of Sundial's delayed stages and sounds are still to come in a level. */
    public static int scheduled(ServerLevel level) {
        return SCHEDULED.count(level) + SECONDARIES.count(level);
    }

    /** Sundial's second stages still to come, for BlastSavedData. */
    public static ListTag save(ServerLevel level) {
        ListTag list = new ListTag();
        for (Secondary secondary : SECONDARIES.in(level)) {
            CompoundTag tag = new CompoundTag();
            tag.putDouble("x", secondary.center().x);
            tag.putDouble("y", secondary.center().y);
            tag.putDouble("z", secondary.center().z);
            tag.putLong("due", secondary.due());
            list.add(tag);
        }
        return list;
    }

    public static void load(ServerLevel level, List<CompoundTag> list) {
        for (CompoundTag tag : list) {
            Vec3 center = new Vec3(Nbt.getDouble(tag, "x"), Nbt.getDouble(tag, "y"), Nbt.getDouble(tag, "z"));
            SECONDARIES.add(level, new Secondary(center, Nbt.getLong(tag, "due")));
        }
    }

    public static void detonate(ServerLevel level, Vec3 center) {
        // Gnomon: a crack and a flash that light the whole sky, a jolt through the ground around it, and up close
        // the burst itself.
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y, center.z, 1, 0, 0, 0, 0);
        GnomonBurst.start(level, center);
        for (ServerPlayer player : level.players()) {
            double distance = player.position().distanceTo(center);
            float jolt = distance < LOCAL_REACH ? GNOMON_JOLT * (float) (1.0 - distance / LOCAL_REACH) : 0.0F;
            float glare = distance < GNOMON_BURST_VIEW ? 0.0F : GNOMON_FLASH * flash(distance);
            Platform.sendToPlayer(player, new BlastEffectsPayload(jolt, glare, true));
            // Both blasts in one sound, a second apart as they go off, arriving at the speed of sound: heard
            // everywhere, and carried with the player, so being flung or running off does not leave the roar behind.
            float volume = (float) Mth.clamp(1.4 - distance / QUAKE_REACH, 0.5, 1.0);
            schedule(level, BlastScale.soundDelayTicks(distance), later -> {
                if (stillHere(player, later)) {
                    player.connection.send(new ClientboundSoundEntityPacket(ModSounds.SUNDIAL_BLAST.holder(), SoundSource.BLOCKS,
                        player, volume, 1.0F, later.getRandom().nextLong()));
                }
            });
        }
        SECONDARIES.add(level, new Secondary(center, level.getGameTime() + SECONDARY_DELAY_TICKS));
    }

    private static void secondary(ServerLevel level, Vec3 center) {
        NukeDetonation.detonate(level, center, BLAST);
        WorldRuin.start(level, center, BLAST);
        NuclearWinter.start(level);
        SundialPanic.quake(level, center);
        // The shock front runs out with the roar; each client raises its wall of dust where it crosses the land.
        ShockFrontPayload front = new ShockFrontPayload(center.x, center.y, center.z);
        for (ServerPlayer player : level.players()) {
            Platform.sendToPlayer(player, front);
            double distance = player.position().distanceTo(center);
            if (distance > LOCAL_REACH) {
                Platform.sendToPlayer(player, new BlastEffectsPayload(0.0F, flash(distance), true));
            }
            if (distance < QUAKE_REACH) {
                // Half a minute of the ground heaving, full strength near the blast; far out, below the strength
                // that deafens, so the roar still comes through when it arrives.
                float quake = distance <= LOCAL_REACH ? 1.0F : QUAKE_MAX_INTENSITY * (float) (1.0 - distance / QUAKE_REACH);
                schedule(level, (int) (distance / QUAKE_BLOCKS_PER_TICK), later -> {
                    if (stillHere(player, later)) {
                        Platform.sendToPlayer(player, new BlastEffectsPayload(quake, 0.0F, true));
                    }
                });
            }
        }
    }

    /** The flash's strength at a distance: blinding near the blast, and still lighting the sky at the far end. */
    private static float flash(double distance) {
        return (float) Mth.clamp(1.0 - (distance - LOCAL_REACH) / QUAKE_REACH, FAR_FLASH, 1.0);
    }

    private static boolean stillHere(ServerPlayer player, ServerLevel level) {
        return !player.isRemoved() && player.level() == level;
    }

    private static void schedule(ServerLevel level, int delayTicks, Consumer<ServerLevel> action) {
        SCHEDULED.add(level, new Scheduled(level.getGameTime() + delayTicks, action));
    }
}
