package dev.ultrasplosive.explosion;

import dev.ultrasplosive.sound.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Kicks off every part of a nuclear detonation at a point, sized by the given settings. */
public final class NukeDetonation {
    private static final float BASE_EXPLOSION_POWER = 12.0F;

    private NukeDetonation() {
    }

    public static void detonate(ServerLevel level, Vec3 center, NukeSettings settings) {
        BlastEffects.trigger(level, center, settings);
        // The vanilla explosion only hurts entities (no block damage); its power grows gently with yield.
        float power = (float) (BASE_EXPLOSION_POWER * Math.sqrt(settings.yield()));
        level.explode(null, null, null, center.x, center.y, center.z, power, false, Level.ExplosionInteraction.NONE,
            ParticleTypes.EXPLOSION, ParticleTypes.EXPLOSION_EMITTER, ModSounds.NUKE_BLAST);
        BlockPos block = BlockPos.containing(center);
        BlastAftereffects.start(level, center, settings);
        if (settings.crater()) {
            CraterDestruction.start(level, block, settings);
        }
        if (settings.fires()) {
            BlastFires.start(level, block, settings);
        }
        MushroomCloud.start(level, center, settings);
        FalloutGeiger.start(level, center, settings);
    }
}
