package dev.ultrasplosive.explosion;

import dev.ultrasplosive.network.BlastGloomPayload;
import dev.ultrasplosive.sound.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** Kicks off every part of a nuclear detonation at a point, sized by the given settings. */
public final class NukeDetonation {
    private static final float BASE_EXPLOSION_POWER = 12.0F;
    /** Inside the fireball nothing survives; out to the thermal radius everything living catches fire. */
    private static final double FIREBALL_RADIUS = 22.0;
    private static final double THERMAL_RADIUS = 90.0;
    private static final double GLOOM_SEND_RADIUS = 360.0;
    private static final int GLOOM_BASE_TICKS = 20 * 90;
    private static final int GLOOM_PER_YIELD_TICKS = 20 * 30;
    private static final int STORM_BASE_TICKS = 20 * 120;
    private static final int STORM_PER_YIELD_TICKS = 20 * 60;

    private NukeDetonation() {
    }

    public static void detonate(ServerLevel level, Vec3 center, NukeSettings settings) {
        BlastEffects.trigger(level, center, settings);
        // The vanilla explosion only hurts entities (no block damage); its power grows gently with yield.
        float power = (float) (BASE_EXPLOSION_POWER * Math.sqrt(settings.yield()));
        level.explode(null, null, null, center.x, center.y, center.z, power, false, Level.ExplosionInteraction.NONE,
            ParticleTypes.EXPLOSION, ParticleTypes.EXPLOSION_EMITTER, ModSounds.NUKE_BLAST);
        vaporizeAndIgnite(level, center, settings);
        BlockPos block = BlockPos.containing(center);
        BlastAftereffects.start(level, center, settings);
        BlastDebris.start(level, center, settings);
        if (settings.crater()) {
            CraterDestruction.start(level, block, settings);
        }
        if (settings.fires()) {
            BlastFires.start(level, block, settings);
        }
        MushroomCloud.start(level, center, settings);
        FalloutGeiger.start(level, center, settings);
        darkenSky(level, center, settings);
    }

    /** Everything inside the fireball is gone; everything living within the thermal pulse burns. */
    private static void vaporizeAndIgnite(ServerLevel level, Vec3 center, NukeSettings settings) {
        double fireball = settings.scale(FIREBALL_RADIUS);
        double thermal = settings.scale(THERMAL_RADIUS);
        AABB reach = new AABB(center, center).inflate(thermal);
        for (Entity entity : level.getEntities((Entity) null, reach, e -> !(e instanceof LightningBolt))) {
            double distance = entity.position().distanceTo(center);
            if (distance <= fireball) {
                if (entity instanceof LivingEntity living) {
                    if (!living.hurt(level.damageSources().explosion(null, null), 1000.0F)) {
                        continue;
                    }
                } else if (!(entity instanceof Player)) {
                    entity.discard();
                }
                level.sendParticles(ParticleTypes.LARGE_SMOKE, entity.getX(), entity.getY(0.5), entity.getZ(),
                    16, 0.4, 0.6, 0.4, 0.02);
            } else if (distance <= thermal && entity instanceof LivingEntity living) {
                float seconds = (float) (4.0 + 8.0 * (1.0 - distance / thermal));
                living.igniteForSeconds(seconds);
            }
        }
    }

    /** The cloud blots out the sun: clients dim the world around ground zero, and a storm rolls in. */
    private static void darkenSky(ServerLevel level, Vec3 center, NukeSettings settings) {
        int duration = (int) (GLOOM_BASE_TICKS + GLOOM_PER_YIELD_TICKS * settings.yield());
        BlastGloomPayload payload = new BlastGloomPayload(center.x, center.y, center.z, (float) settings.yield(), duration);
        double reach = settings.scale(GLOOM_SEND_RADIUS);
        for (ServerPlayer player : level.players()) {
            if (player.position().distanceToSqr(center) <= reach * reach) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        }
        int storm = (int) (STORM_BASE_TICKS + STORM_PER_YIELD_TICKS * settings.yield());
        level.setWeatherParameters(0, storm, true, true);
    }
}
