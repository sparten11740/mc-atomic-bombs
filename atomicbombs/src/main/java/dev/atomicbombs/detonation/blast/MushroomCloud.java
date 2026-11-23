package dev.atomicbombs.detonation.blast;

import dev.atomicbombs.detonation.BlastEnvironment;
import dev.atomicbombs.detonation.BlastScale;
import dev.atomicbombs.detonation.LevelTasks;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.detonation.terrain.CraterDestruction;
import dev.atomicbombs.registry.ModParticles;
import dev.atomicbombs.registry.ModSounds;
import dev.atomicbombs.util.Particles;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
//? if >=1.21.2
/*import net.minecraft.world.entity.EntitySpawnReason;*/
//? if >=1.21.9
/*import net.minecraft.core.particles.ColorParticleOption;*/
//? if >=26.2
/*import net.minecraft.world.entity.EntityTypes;*/

/**
 * Server-side driver for the nuke's mushroom cloud. It places a small number of very large, long-lived puff
 * particles ({@link ModParticles}) on the cloud's surfaces, so the cloud reads as a solid mass while each
 * client only tracks a few thousand particles.
 */
public final class MushroomCloud {
    /** How the push on players grows with the blast's size: a Fat Man's as before, Sundial's (five times) about 3.6 times as hard. */
    private static final double PUSH_SCALING = 0.8;

    // Timeline in ticks. The column takes RISE_TICKS to reach full height and emission stops at EMIT_TICKS, dwindling
    // over the last FADE_TICKS (Sundial's at its own, much later); smoke puffs then live another 21-38 s on the
    // client, so the cloud lingers well past the end of emission. SkyPlumeClient's cloud rises and spreads its cap on
    // the same timeline, and is gone when this one is.
    public static final int RISE_TICKS = 220;
    private static final int EMIT_TICKS = 900;
    private static final int FADE_TICKS = 200;
    /** Fed at full strength until this tick, the cloud thins out after and is gone once the puffs sent then are. */
    public static final int FULL_EMIT_TICKS = EMIT_TICKS - FADE_TICKS;
    /** Sundial's cloud stands over the winter it brings: fed at full strength this long, then thinning for a minute. */
    public static final int SUNDIAL_FULL_EMIT_TICKS = 20 * 60 * 11;
    private static final int SUNDIAL_FADE_TICKS = 20 * 60;
    private static final int FIREBALL_TICKS = 110;
    private static final int SKIRT_TICKS = 240;
    public static final int CAP_START_TICKS = 40;
    /** When the cap has spread to its full width. */
    public static final int CAP_FULL_TICKS = 460;

    // Shape in blocks.
    /** The stem widens from BlastScale.STEM_RADIUS at the ground to this under the cap. */
    private static final double STEM_RADIUS_TOP = 21.0;
    private static final double CAP_RADIUS = 68.0;
    private static final double CAP_HEIGHT_RATIO = 0.42;
    private static final double WAVE_TERRAIN_FOLLOW = 24.0;
    // How far below the detonation point the column base may sink to follow the crater floor as it is dug.
    private static final double CRATER_FOLLOW = 40.0;

    // Budget. One puff is one particle on every viewer's client and lives 21-38 s, so ~20/tick settles around
    // 11-12k live particles per client, still under the 16k particle cap. The level-wide budget is split across
    // clouds so stacked nukes stay bounded.
    private static final double PUFFS_PER_TICK = 20.0;
    /** The column has to look solid the moment it stands, with nothing yet built up from earlier puffs. */
    private static final double RISE_BOOST = 1.6;
    private static final double MIN_PUFFS_PER_CLOUD = 4.0;
    private static final int MAX_ACTIVE = 4;
    // A larger cloud has the same budget over far more surface, so from these yields on it uses larger puffs.
    private static final double BIG_PUFF_YIELD = 1.4;
    private static final double HUGE_PUFF_YIELD = 2.8;
    /** The fireball's radius at yield 1 as it forms, and how much it swells by the end of FIREBALL_TICKS. */
    private static final double FIREBALL_RADIUS = 8.0;
    private static final double FIREBALL_SWELL = 18.0;
    /**
     * Only players this close to the blast are sent its puffs, times the yield from 1 up. Not less for a smaller blast:
     * SkyPlumeClient draws the cloud into the sky from the edge of this reach on, which so close looks pasted on.
     */
    private static final double VIEW_DISTANCE = 320.0;
    /** Puffs are not sent to players further away than this; beyond it the cloud is SkyPlumeClient's sky sprite. */
    private static final double PARTICLE_SEND_DISTANCE = 512.0;
    // The blast wave has its own short-lived budget: wave puffs die in ~2-3 s, so even 32/tick peaks near 2k live.
    private static final int WAVE_PUFFS_PER_TICK = 32;
    // Wilson cloud: the condensation dome that forms in the low-pressure phase behind the shock front and
    // evaporates within seconds. Its shell trails the front and rides outward with it.
    private static final int WILSON_START_TICKS = 8;
    private static final int WILSON_END_TICKS = 56;
    private static final int WILSON_PUFFS_PER_TICK = 36;
    private static final double WILSON_SHELL_FRACTION = 0.72;
    // Any water across the blast site boils off for the first twenty seconds: each tick a handful of spots out to
    // STEAM_RADIUS, a little beyond the fires, are probed, and every one that turns out to be water gives off steam.
    private static final int STEAM_TICKS = 400;
    private static final int STEAM_PROBES_PER_TICK = 28;
    private static final double STEAM_RADIUS = 110.0;
    // Charge separation in the rising column discharges as lightning around the stem and the cap.
    private static final int LIGHTNING_START_TICKS = 40;
    private static final int LIGHTNING_END_TICKS = 700;
    private static final double LIGHTNING_CHANCE_PER_TICK = 0.04;

    private static final LevelTasks<Cloud> CLOUDS = LevelTasks.concurrent(MAX_ACTIVE);

    private MushroomCloud() {
    }

    /** How many are running in a level. */
    public static int running(ServerLevel level) {
        return CLOUDS.count(level);
    }

    /** How far a blast's fireball reaches at its widest; FireballClient engulfs the players inside it in fire. */
    public static double fireballRadius(double yield) {
        return (FIREBALL_RADIUS + FIREBALL_SWELL) * BlastScale.cloudScale(yield);
    }

    public static void start(ServerLevel level, Vec3 center, NukeSettings settings, BlastEnvironment environment) {
        CLOUDS.add(level, new Cloud(center, settings, environment));
    }

    /** How far from a blast of a yield its particle cloud can be seen at most: the furthest it sends puffs. */
    public static double particleReach(double yield) {
        return Math.min(PARTICLE_SEND_DISTANCE, viewDistance(yield));
    }

    /** How close players have to be to a blast of a yield to be sent its puffs (and its push). */
    private static double viewDistance(double yield) {
        return VIEW_DISTANCE * Math.max(1.0, yield);
    }

    private static final class Cloud implements LevelTasks.Task {
        private final Vec3 center;
        /** Size multiplier from the bomb's yield; every length in the shape constants is multiplied by it. */
        private final double scale;
        /** The scale of the cloud itself, which has to stay within sight; the blast wave and steam use the whole of {@link #scale}. */
        private final double cloudScale;
        /** How much water there is at ground zero: steams, whitens the column and swaps dust for spray. */
        private final double wet;
        /** An underwater burst throws up a spray column instead of a fire stem, like Crossroads Baker. */
        private final boolean submerged;
        private final Set<UUID> pushedPlayers = new HashSet<>();
        /** Particle packets queued during this tick, sent as one bundle per viewer by {@link #flush}. */
        private final List<ClientboundLevelParticlesPacket> outgoing = new ArrayList<>();
        /** When emission stops, and how long before that it starts to thin out. */
        private final int emitTicks;
        private final int fadeTicks;
        private int age;
        private double puffCredit;
        /** Terrain height at ground zero; drops to the crater floor as {@link CraterDestruction} digs it out. */
        private double floorY;

        private Cloud(Vec3 center, NukeSettings settings, BlastEnvironment environment) {
            this.center = center;
            this.scale = settings.yield();
            this.fadeTicks = settings.sundialClass() ? SUNDIAL_FADE_TICKS : FADE_TICKS;
            this.emitTicks = (settings.sundialClass() ? SUNDIAL_FULL_EMIT_TICKS : FULL_EMIT_TICKS) + fadeTicks;
            this.cloudScale = BlastScale.cloudScale(scale);
            this.wet = environment.waterFraction();
            this.submerged = environment.submerged();
            this.floorY = center.y;
        }

        private int skirtTicks() {
            // Over water the skirt is the base surge, a ring of mist that keeps rolling long after dust would settle.
            return wet > 0.3 ? SKIRT_TICKS * 2 : SKIRT_TICKS;
        }

        @Override
        public boolean tick(ServerLevel level) {
            age++;
            // The level-wide puff budget is shared between the clouds in it.
            double puffsPerTick = Math.max(MIN_PUFFS_PER_CLOUD, PUFFS_PER_TICK / CLOUDS.count(level));
            double reach = viewDistance(scale);
            List<ServerPlayer> viewers = level.players().stream()
                .filter(player -> player.position().distanceToSqr(center) <= reach * reach)
                .toList();
            if (viewers.isEmpty()) {
                return age >= emitTicks;
            }
            floorY = groundY(level, center.x, center.z, CRATER_FOLLOW * scale, 0.0);

            RandomSource random = level.getRandom();
            if (age <= BlastScale.BLAST_WAVE_TICKS) {
                emitShockwave(level, random);
                pushPlayers(level, viewers);
            }
            if (age >= WILSON_START_TICKS && age <= WILSON_END_TICKS) {
                emitWilsonCloud(level, random);
            }
            if (age <= STEAM_TICKS) {
                emitSteam(level, random);
            }
            if (age <= FIREBALL_TICKS && age % 2 == 0) {
                emitSparks(level);
            }
            if (age >= LIGHTNING_START_TICKS && age <= LIGHTNING_END_TICKS
                && random.nextDouble() < LIGHTNING_CHANCE_PER_TICK * Math.sqrt(scale)) {
                strikeLightning(level, random);
            }

            // Fractional credit lets the budget be split unevenly across clouds without losing puffs to rounding.
            double strength = Math.min(1.0, (emitTicks - age) / (double) fadeTicks);
            puffCredit += puffsPerTick * strength * (age <= RISE_TICKS ? RISE_BOOST : 1.0);
            while (puffCredit >= 1.0) {
                puffCredit -= 1.0;
                emitPuff(level, random);
            }
            flush(viewers);
            return age >= emitTicks;
        }

        /** 0..1 progress of the column's rise, eased out so it surges early and slows near full height. */
        private double riseFraction() {
            double t = Math.min(1.0, age / (double) RISE_TICKS);
            return 1.0 - (1.0 - t) * (1.0 - t);
        }

        /** Current rise speed of the column top in blocks per tick (derivative of riseFraction). */
        private double riseSpeed() {
            double t = Math.min(1.0, age / (double) RISE_TICKS);
            return columnHeight() * 2.0 * (1.0 - t) / RISE_TICKS;
        }

        /** Where the column starts: just above the crater floor, so the cloud climbs out of the hole. */
        private double columnBase() {
            return floorY + 1.0;
        }

        /** Full column height; grows with crater depth so the cap still ends up at the same altitude. */
        private double columnHeight() {
            return center.y + 1.5 + BlastScale.STEM_HEIGHT * cloudScale - columnBase();
        }

        /** Fireball centre: starts on the crater floor and drifts upward with the column as it swells. */
        private double fireballY(double top) {
            return columnBase() + 2.0 + 0.5 * top;
        }

        private ParticleOptions smoke() {
            return scale >= HUGE_PUFF_YIELD ? ModParticles.NUKE_SMOKE_HUGE.get()
                : scale >= BIG_PUFF_YIELD ? ModParticles.NUKE_SMOKE_BIG.get() : ModParticles.NUKE_SMOKE.get();
        }

        private ParticleOptions fire() {
            return scale >= HUGE_PUFF_YIELD ? ModParticles.NUKE_FIRE_HUGE.get()
                : scale >= BIG_PUFF_YIELD ? ModParticles.NUKE_FIRE_BIG.get() : ModParticles.NUKE_FIRE.get();
        }

        private double capRadius() {
            double t = Mth.clamp((age - CAP_START_TICKS) / (double) (CAP_FULL_TICKS - CAP_START_TICKS), 0.0, 1.0);
            return CAP_RADIUS * cloudScale * t * (2.0 - t);
        }

        private void emitPuff(ServerLevel level, RandomSource random) {
            double roll = random.nextDouble();
            double top = columnHeight() * riseFraction();
            if (age <= FIREBALL_TICKS) {
                if (roll < 0.35) {
                    emitFireballPuff(level, random, top);
                } else if (roll < 0.80) {
                    emitStemPuff(level, random, top);
                } else {
                    emitSkirtPuff(level, random);
                }
                return;
            }

            double capRadius = capRadius();
            boolean skirt = age <= skirtTicks();
            // Roughly stem 40% / cap 45% / skirt 15%; whatever is inactive falls back to the stem.
            if (skirt && roll < 0.15) {
                emitSkirtPuff(level, random);
            } else if (capRadius >= 3.0 && roll < 0.60) {
                emitCapPuff(level, random, top, capRadius);
            } else {
                emitStemPuff(level, random, top);
            }
        }

        private void emitFireballPuff(ServerLevel level, RandomSource random, double top) {
            double grow = age / (double) FIREBALL_TICKS;
            double radius = (FIREBALL_RADIUS + FIREBALL_SWELL * grow) * cloudScale * (0.85 + 0.15 * random.nextDouble());
            // Random direction on the upper hemisphere so the ball swells upward rather than into the ground.
            double dirY = random.nextDouble();
            double horizontal = Math.sqrt(1.0 - dirY * dirY);
            double angle = random.nextDouble() * Mth.TWO_PI;
            double dirX = Math.cos(angle) * horizontal;
            double dirZ = Math.sin(angle) * horizontal;
            if (submerged && grow > 0.35) {
                // Under water the fireball is quenched almost at once; what breaks the surface is a narrow column
                // of spray and steam shot straight up.
                double spread = 0.35;
                send(ModParticles.NUKE_STEAM.get(),
                    center.x + dirX * radius * spread, fireballY(top) + dirY * radius, center.z + dirZ * radius * spread,
                    dirX * 0.04, 0.45 + dirY * 0.25, dirZ * 0.04);
                return;
            }
            send(fire(),
                center.x + dirX * radius, fireballY(top) + dirY * radius, center.z + dirZ * radius,
                dirX * 0.10, dirY * 0.10 + 0.09, dirZ * 0.10);
        }

        private void emitStemPuff(ServerLevel level, RandomSource random, double top) {
            // Half the puffs feed the rising front so the column visibly climbs; the rest keep the shaft filled.
            double f = random.nextBoolean() ? 0.82 + 0.18 * random.nextDouble() : random.nextDouble();
            double radius = Mth.lerp(f, BlastScale.STEM_RADIUS, STEM_RADIUS_TOP) * cloudScale * (0.7 + 0.3 * random.nextDouble());
            double angle = random.nextDouble() * Mth.TWO_PI;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double upward = 0.02 + 0.09 * f;
            double swirl = 0.012;
            // The lower stem keeps glowing well after the fireball has lifted, so the column reads as a pillar of
            // fire that only slowly chokes into smoke.
            boolean glowing = age < FIREBALL_TICKS * 3 && f < 0.4;
            ParticleOptions type;
            if (submerged && f < 0.6) {
                // The lower column of an underwater burst is water and steam thrown up, not fire.
                type = ModParticles.NUKE_STEAM.get();
            } else if (!glowing && wet > 0.3 && random.nextDouble() < wet * 0.5) {
                type = ModParticles.NUKE_STEAM.get();
            } else {
                type = glowing ? fire() : smoke();
            }
            send(type,
                center.x + cos * radius, columnBase() + top * f, center.z + sin * radius,
                cos * 0.006 - sin * swirl, upward, sin * 0.006 + cos * swirl);
        }

        private void emitCapPuff(
            ServerLevel level, RandomSource random, double top, double radius
        ) {
            double capY = columnBase() + top;
            double capHeight = radius * CAP_HEIGHT_RATIO;
            double angle = random.nextDouble() * Mth.TWO_PI;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            // Puffs ride upward at the column's current speed; their velocity decay on the client roughly
            // follows the eased rise, so early cap puffs end up near the final cap instead of being left behind.
            double lift = riseSpeed() * 0.9;

            double distance;
            double y;
            double outward;
            double vy;
            if (random.nextDouble() < 0.6) {
                // Crown: a rounded dome over the whole cap, sqrt-sampled for even coverage.
                distance = radius * Math.sqrt(random.nextDouble());
                double n = distance / radius;
                y = capY + capHeight * Math.pow(Math.max(0.0, 1.0 - n * n), 0.8);
                outward = 0.015 + 0.03 * n;
                vy = lift + 0.012;
            } else {
                // Roll: the lower half of a torus around the rim, which curls out and down as it drifts.
                double major = radius * 0.62;
                double minor = radius * 0.38;
                double phi = Math.PI + random.nextDouble() * Math.PI;
                distance = major + minor * Math.cos(phi);
                y = capY + minor * Math.sin(phi) * 0.7;
                outward = 0.03;
                vy = lift - 0.012;
            }
            // A wet burst's cap is a cauliflower of steam shot through with smoke rather than pure soot.
            double steamShare = submerged ? 0.6 : wet * 0.35;
            ParticleOptions type = random.nextDouble() < steamShare ? ModParticles.NUKE_STEAM.get() : smoke();
            send(type,
                center.x + cos * distance, y, center.z + sin * distance,
                cos * outward - sin * 0.008, vy, sin * outward + cos * 0.008);
        }

        private void emitSkirtPuff(ServerLevel level, RandomSource random) {
            // Ground dust surging outward from the base during the first seconds. It hugs the terrain, so it
            // rolls across the crater bowl as that is dug out rather than hovering at the old ground level.
            double grow = age / (double) skirtTicks();
            double radius = (12.0 + 40.0 * grow) * scale * (0.85 + 0.15 * random.nextDouble());
            double angle = random.nextDouble() * Mth.TWO_PI;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double x = center.x + cos * radius;
            double z = center.z + sin * radius;
            double outward = 0.02 + 0.06 * (1.0 - grow);
            // Over water this is the base surge: mist, not dust.
            int surface = surfaceAt(level, x, z);
            ParticleOptions type = isWater(level, x, surface, z) ? ModParticles.NUKE_STEAM.get() : smoke();
            send(type,
                x, clampHeight(surface, CRATER_FOLLOW * scale, 8.0) + 0.5 + random.nextDouble() * 3.0, z,
                cos * outward, 0.012, sin * outward);
        }

        /** A dome of white condensation a little behind the shock front, flattened toward the ground. */
        private void emitWilsonCloud(ServerLevel level, RandomSource random) {
            double radius = waveRadius() * WILSON_SHELL_FRACTION;
            double speed = waveSpeed() * WILSON_SHELL_FRACTION;
            if (radius < 6.0) {
                return;
            }
            for (int i = 0; i < WILSON_PUFFS_PER_TICK; i++) {
                double dirY = 0.08 + 0.92 * random.nextDouble();
                double horizontal = Math.sqrt(1.0 - dirY * dirY);
                double angle = random.nextDouble() * Mth.TWO_PI;
                double dirX = Math.cos(angle) * horizontal;
                double dirZ = Math.sin(angle) * horizontal;
                double flatten = 0.7;
                send(ModParticles.NUKE_WILSON.get(),
                    center.x + dirX * radius, center.y + 2.0 + dirY * radius * flatten, center.z + dirZ * radius,
                    dirX * speed, dirY * speed * flatten, dirZ * speed);
            }
        }

        /**
         * Water anywhere on the blast site boils: random spots are probed each tick and every one that is water
         * gives off steam, so a lake, a river or the open sea all steam in proportion to how much of them there is.
         * The heat front spreads over the first three seconds, and the boiling eases off toward the end.
         */
        private void emitSteam(ServerLevel level, RandomSource random) {
            int probes = (int) Math.ceil(STEAM_PROBES_PER_TICK * Math.sqrt(scale));
            double reach = STEAM_RADIUS * scale * (0.3 + 0.7 * Math.min(1.0, age / 60.0));
            double fade = 1.0 - age / (double) STEAM_TICKS;
            boolean hissed = false;
            for (int i = 0; i < probes; i++) {
                double distance = reach * Math.sqrt(random.nextDouble());
                double angle = random.nextDouble() * Mth.TWO_PI;
                double x = center.x + Math.cos(angle) * distance;
                double z = center.z + Math.sin(angle) * distance;
                int surface = surfaceAt(level, x, z);
                if (!isWater(level, x, surface, z)) {
                    continue;
                }
                double y = clampHeight(surface, WAVE_TERRAIN_FOLLOW, WAVE_TERRAIN_FOLLOW) + 0.3;
                // Closer to ground zero the water boils harder: faster, taller plumes.
                double heat = 1.0 - distance / (STEAM_RADIUS * scale);
                send(ModParticles.NUKE_STEAM.get(), x, y, z,
                    (random.nextDouble() - 0.5) * 0.02, (0.05 + 0.12 * heat) * (0.4 + 0.6 * fade) + random.nextDouble() * 0.03,
                    (random.nextDouble() - 0.5) * 0.02);
                if (!hissed && age % 25 == 0) {
                    hissed = true;
                    level.playSound(null, x, y, z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 2.5F, 0.55F + random.nextFloat() * 0.2F);
                }
            }
        }

        /** Whether the top block of a column, as found by {@link #surfaceAt}, is water. */
        private static boolean isWater(ServerLevel level, double x, int surface, double z) {
            return surface != Integer.MIN_VALUE
                && level.getFluidState(BlockPos.containing(x, surface - 1, z)).is(FluidTags.WATER);
        }

        /** Visual-only lightning around the column: from the ground up the stem, or hanging in the cap. */
        private void strikeLightning(ServerLevel level, RandomSource random) {
            double top = columnHeight() * riseFraction();
            double angle = random.nextDouble() * Mth.TWO_PI;
            double x;
            double y;
            double z;
            if (random.nextDouble() < 0.6) {
                // Stem: a bolt rising from the ground just outside the glowing column.
                double radius = BlastScale.STEM_RADIUS * scale + 4.0 + random.nextDouble() * 6.0;
                x = center.x + Math.cos(angle) * radius;
                z = center.z + Math.sin(angle) * radius;
                y = surfaceY(level, x, z);
            } else {
                // Cap: a bolt inside the rolling cloud itself.
                double radius = capRadius() * (0.3 + 0.5 * random.nextDouble());
                x = center.x + Math.cos(angle) * radius;
                z = center.z + Math.sin(angle) * radius;
                y = columnBase() + top - 8.0 + random.nextDouble() * 10.0;
            }
            // 26.2 keeps the vanilla entity types in a class of their own.
            //? if >=26.2 {
            /*LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
            *///?} else if >=1.21.2 {
            /*LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
            *///?} else {
            LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
            //?}
            if (bolt != null) {
                bolt.moveTo(x, y, z);
                bolt.setVisualOnly(true);
                level.addFreshEntity(bolt);
            }
        }

        private void emitSparks(ServerLevel level) {
            double grow = age / (double) FIREBALL_TICKS;
            double radius = (4.0 + 8.0 * grow) * scale;
            double fireballY = fireballY(columnHeight() * riseFraction());
            sendBatch(ParticleTypes.FLAME,
                center.x, fireballY + radius * 0.4, center.z, 20, radius * 0.5, radius * 0.35, 0.10);
            if (age % 4 == 0) {
                sendBatch(ParticleTypes.LAVA, center.x, fireballY - 0.5, center.z, 6, radius * 0.4, 1.0, 0.0);
            }
        }

        /** Blast-wave front radius, eased out: it tears away fast and loses speed as it spreads. */
        private double waveRadius() {
            return BlastScale.BLAST_WAVE_RADIUS * scale * BlastScale.waveProgress(age);
        }

        /** Current speed of the wave front in blocks per tick (derivative of waveRadius). */
        private double waveSpeed() {
            return BlastScale.BLAST_WAVE_RADIUS * scale * BlastScale.waveProgressPerTick(age);
        }

        private void emitShockwave(ServerLevel level, RandomSource random) {
            if (age == 1) {
                //? if >=1.21.9 {
                /*sendBatch(ColorParticleOption.create(ParticleTypes.FLASH, -1), center.x, center.y + 1, center.z, 1, 0, 0, 0);
                *///?} else {
                sendBatch(ParticleTypes.FLASH, center.x, center.y + 1, center.z, 1, 0, 0, 0);
                //?}
                sendBatch(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y + 1, center.z, 1, 0, 0, 0);
            }
            // A wall of dust on the wave front. Each puff is launched at the front's current speed; its drag on
            // the client roughly mirrors the front slowing down, so the wall stays together as it travels.
            double radius = waveRadius();
            double speed = waveSpeed();
            double spin = age * 0.37;
            for (int i = 0; i < WAVE_PUFFS_PER_TICK; i++) {
                // Stratified angles (one puff per slice, jittered) keep the ring gap-free without visible spokes.
                double angle = (i + random.nextDouble()) * Mth.TWO_PI / WAVE_PUFFS_PER_TICK + spin;
                double cos = Math.cos(angle);
                double sin = Math.sin(angle);
                double distance = radius * (0.95 + 0.07 * random.nextDouble());
                double x = center.x + cos * distance;
                double z = center.z + sin * distance;
                double ground = surfaceY(level, x, z);
                double y = ground + 0.5 + random.nextDouble() * 7.0;
                double outward = speed * (0.85 + 0.3 * random.nextDouble());
                // Every third puff is thrown higher so the wall has a rolling, tumbling top edge.
                double lift = i % 3 == 0 ? 0.28 : 0.08 + random.nextDouble() * 0.08;
                send(ModParticles.NUKE_WAVE.get(), x, y, z,
                    cos * outward - sin * 0.02, lift, sin * outward + cos * 0.02);
                if (i % 3 == 1) {
                    emitTornGround(level, x, ground, z, cos * outward, sin * outward);
                }
            }
        }

        /**
         * The front tears up the ground it crosses: chips of whatever it is passing over fly with it, or sheets of
         * spray where it is crossing water.
         */
        private void emitTornGround(ServerLevel level, double x, double ground, double z, double vx, double vz) {
            BlockPos under = BlockPos.containing(x, ground - 0.5, z);
            if (!level.isLoaded(under)) {
                return;
            }
            BlockState surface = level.getBlockState(under);
            if (surface.isAir()) {
                return;
            }
            if (surface.getFluidState().is(FluidTags.WATER)) {
                send(ModParticles.NUKE_STEAM.get(), x, ground + 1.0, z, vx * 0.8, 0.22, vz * 0.8);
                sendBatch(ParticleTypes.SPLASH, x, ground + 0.5, z, 10, 1.5, 0.5, 0.4);
            } else if (surface.getFluidState().isEmpty()) {
                sendBatch(new BlockParticleOption(ParticleTypes.BLOCK, surface), x, ground + 1.5, z, 5, 1.5, 1.0, 0.35);
            }
        }

        /** Terrain height under the wave so the dust wall hugs hills instead of floating at the blast's altitude. */
        private double surfaceY(ServerLevel level, double x, double z) {
            return groundY(level, x, z, WAVE_TERRAIN_FOLLOW, WAVE_TERRAIN_FOLLOW);
        }

        /**
         * Terrain height at a column, clamped to at most {@code down} below and {@code up} above the detonation
         * point. Unloaded chunks report the detonation height.
         */
        private double groundY(ServerLevel level, double x, double z, double down, double up) {
            return clampHeight(surfaceAt(level, x, z), down, up);
        }

        /** The heightmap surface at a column (the first block above ground or water), or MIN_VALUE when unloaded. */
        private int surfaceAt(ServerLevel level, double x, double z) {
            BlockPos probe = BlockPos.containing(x, center.y, z);
            return level.isLoaded(probe) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, probe.getX(), probe.getZ()) : Integer.MIN_VALUE;
        }

        /** A surface height from {@link #surfaceAt}, clamped around the detonation point; unloaded is its height. */
        private double clampHeight(int surface, double down, double up) {
            return surface == Integer.MIN_VALUE ? center.y : Mth.clamp(surface, center.y - down, center.y + up);
        }

        private void pushPlayers(ServerLevel level, List<ServerPlayer> viewers) {
            double waveRadius = waveRadius();
            double reach = BlastScale.BLAST_WAVE_RADIUS * scale;
            for (ServerPlayer player : viewers) {
                double distance = player.position().distanceTo(center);
                if (player.isSpectator() || distance >= reach || distance > waveRadius || !pushedPlayers.add(player.getUUID())) {
                    continue;
                }
                double falloff = 1.0 - distance / reach;
                // The front arrives: wind roars past, louder the closer they stood.
                player.connection.send(new ClientboundSoundPacket(
                    ModSounds.NUKE_WIND.holder(), SoundSource.WEATHER, player.getX(), player.getEyeY(), player.getZ(),
                    (float) (0.5 + 0.7 * falloff), 0.85F + level.getRandom().nextFloat() * 0.3F, level.getRandom().nextLong()
                ));
                if (distance <= BlastScale.WAVE_DEAD_ZONE) {
                    continue;
                }
                double dx = player.getX() - center.x;
                double dz = player.getZ() - center.z;
                double horizontalDistance = Math.hypot(dx, dz);
                if (horizontalDistance < 0.001) {
                    continue;
                }
                // Bigger blasts throw harder, not just further: Sundial's slams players into whatever stands behind them.
                double force = falloff * Math.pow(scale, PUSH_SCALING);
                double push = 2.8 * force;
                BlastEffects.fling(player, new Vec3(dx / horizontalDistance * push, 0.65 * force, dz / horizontalDistance * push));
            }
        }

        /** Count 0 is vanilla's "one particle with exactly this velocity" mode; used for every puff. */
        private void send(ParticleOptions type, double x, double y, double z, double xd, double yd, double zd) {
            outgoing.add(Particles.farPacket(type, x, y, z, (float) xd, (float) yd, (float) zd, 1.0F, 0));
        }

        /** Count > 0 spawns a gaussian-scattered batch with random velocity; used for the vanilla accents. */
        private void sendBatch(
            ParticleOptions type, double x, double y, double z, int count, double horizontalSpread, double verticalSpread, double speed
        ) {
            outgoing.add(Particles.farPacket(type, x, y, z,
                (float) horizontalSpread, (float) verticalSpread, (float) horizontalSpread, (float) speed, count));
        }

        /**
         * Sends this tick's particles. Each packet is built once and every viewer gets one bundle of the ones
         * near enough to render (the same 512-block cut-off sendParticles applies), instead of a fresh packet per
         * viewer per particle: a couple of thousand packets a second per viewer in the first seconds.
         */
        private void flush(List<ServerPlayer> viewers) {
            if (outgoing.isEmpty()) {
                return;
            }
            for (ServerPlayer player : viewers) {
                List<Packet<? super ClientGamePacketListener>> near = new ArrayList<>(outgoing.size());
                for (ClientboundLevelParticlesPacket packet : outgoing) {
                    if (player.distanceToSqr(packet.getX(), packet.getY(), packet.getZ()) <= PARTICLE_SEND_DISTANCE * PARTICLE_SEND_DISTANCE) {
                        near.add(packet);
                    }
                }
                if (!near.isEmpty()) {
                    player.connection.send(new ClientboundBundlePacket(near));
                }
            }
            outgoing.clear();
        }
    }
}
