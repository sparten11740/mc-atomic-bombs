package dev.atomicbombs.detonation;

import dev.atomicbombs.util.Nbt;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/**
 * What the living world does about Sundial. Through the countdown every creature that is not a monster and is
 * within the siren's reach runs from it: animals bolt, calling out as they go, and villagers drop what they are
 * doing and run the same way, each sent a little further every second until the siren stops. Then, when Sundial
 * goes off, its quake throws everything it passes as it runs out through the ground: animals and villagers are
 * knocked off their feet and hurt, and run from ground zero again; items, boats, minecarts and armour stands are
 * tossed in the air. Players feel the quake through their screens instead (BlastEffectsClient), so they are left
 * alone here.
 *
 * <p>The flight is driven by the countdown itself (SundialBlockEntity), so it needs no state of its own; the
 * quake is a level task kept in {@link BlastSavedData}, so a restart part-way through does not leave the far
 * country unshaken.
 */
public final class SundialPanic {
    /** How often, through the countdown, every creature within the siren's reach is sent running again. */
    public static final int FLEE_PERIOD_TICKS = 20;
    /** How far a creature runs at a time, horizontally and vertically; the next second it is sent on again. */
    private static final int FLEE_DISTANCE = 16;
    private static final int FLEE_HEIGHT = 7;
    /** How fast animals run: a bolt rather than a trot, as vanilla's panic has them run from fire. */
    private static final float FLEE_SPEED = 1.5F;
    /** How fast villagers (and any other mob with a brain rather than goals) run: vanilla's panic speed for them. */
    private static final float BRAIN_FLEE_SPEED = 0.75F;
    /** A walk target outlives the second it was set for, so a villager does not stop between two. */
    private static final int WALK_TARGET_TICKS = 2 * FLEE_PERIOD_TICKS;
    /** Chance each second that a running creature cries out. */
    private static final float CRY_CHANCE = 0.2F;
    /** The throw straight up, at no strength and per unit of strength: a hop at the far end, a toss near the blast. */
    private static final double UP_BASE = 0.25;
    private static final double UP_PER_STRENGTH = 0.55;
    /** Loose things (items, boats, stands) are lighter than a creature's leap. */
    private static final double LOOSE_FACTOR = 0.75;
    /** The shove away from ground zero, and the scatter to either side of it, per unit of strength. */
    private static final double OUTWARD_PER_STRENGTH = 0.3;
    private static final double SCATTER_PER_STRENGTH = 0.2;
    /** The knock the quake gives a creature, at no strength and per unit of it; the fall adds its own. */
    private static final float DAMAGE_BASE = 1.0F;
    private static final float DAMAGE_PER_STRENGTH = 3.0F;
    private static final LevelTasks<Quake> QUAKES = LevelTasks.concurrent(Integer.MAX_VALUE);

    private SundialPanic() {
    }

    /** The quake's front, running out from ground zero; everything it passes over in a tick is thrown. */
    private static final class Quake implements LevelTasks.Task {
        private final Vec3 center;
        private final long started;

        private Quake(Vec3 center, long started) {
            this.center = center;
            this.started = started;
        }

        @Override
        public boolean tick(ServerLevel level) {
            // The front runs at the pace players feel it (SundialDetonation's quake), and as far.
            long age = level.getGameTime() - started;
            double outer = age * SundialDetonation.QUAKE_BLOCKS_PER_TICK;
            double inner = outer - SundialDetonation.QUAKE_BLOCKS_PER_TICK;
            if (inner >= SundialDetonation.QUAKE_REACH) {
                return true;
            }
            outer = Math.min(outer, SundialDetonation.QUAKE_REACH);
            // Gathered first: a knock can kill, and the level's entity list is not for changing while walked.
            List<Entity> passed = new ArrayList<>();
            for (Entity entity : level.getAllEntities()) {
                double distance = horizontalDistance(entity, center);
                if (distance >= inner && distance < outer && isShaken(entity)) {
                    passed.add(entity);
                }
            }
            RandomSource random = level.getRandom();
            for (Entity entity : passed) {
                throwUp(level, entity, strength(horizontalDistance(entity, center)), random);
            }
            return false;
        }

        /** The quake's strength at a distance, as players are shaken: full within the local blast, fading to nothing. */
        private static float strength(double distance) {
            if (distance <= SundialDetonation.LOCAL_REACH) {
                return 1.0F;
            }
            double fade = Mth.clamp(1.0 - distance / SundialDetonation.QUAKE_REACH, 0.0, 1.0);
            return SundialDetonation.QUAKE_MAX_INTENSITY * (float) fade;
        }

        /**
         * Tosses a thing into the air; a creature is knocked and hurt by it, and runs from ground zero after. An
         * armour stand is only shoved: blast damage would break it to pieces, as a creeper's does.
         */
        private void throwUp(ServerLevel level, Entity entity, float strength, RandomSource random) {
            boolean creature = entity instanceof LivingEntity && !(entity instanceof ArmorStand);
            double up = (UP_BASE + UP_PER_STRENGTH * strength) * (creature ? 1.0 : LOOSE_FACTOR);
            double outward = OUTWARD_PER_STRENGTH * strength;
            double scatter = SCATTER_PER_STRENGTH * strength;
            Vec3 away = awayFrom(entity, center, random);
            entity.push(
                away.x * outward + (random.nextDouble() - 0.5) * scatter,
                up,
                away.z * outward + (random.nextDouble() - 0.5) * scatter);
            // The new motion reaches the clients at once, as a hit's knockback does.
            entity.hurtMarked = true;
            if (creature && entity instanceof LivingEntity living) {
                // Blast damage: vanilla's own panic counts it as a reason to run, so animals bolt on their own too.
                living.hurt(level.damageSources().explosion(null, null), DAMAGE_BASE + DAMAGE_PER_STRENGTH * strength);
                if (living instanceof PathfinderMob mob && mob.isAlive() && flees(mob)) {
                    runFrom(mob, center, random);
                }
            }
        }
    }

    /**
     * Sends every creature within the siren's reach that can run (see {@link #canRun}) running from Sundial; called
     * once a second while it sounds.
     */
    public static void flee(ServerLevel level, Vec3 center) {
        double reach = SundialDetonation.SIREN_RANGE;
        List<PathfinderMob> hearers = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof PathfinderMob mob && flees(mob)
                && mob.position().distanceToSqr(center) <= reach * reach && canRun(level, mob)) {
                hearers.add(mob);
            }
        }
        RandomSource random = level.getRandom();
        for (PathfinderMob mob : hearers) {
            runFrom(mob, center, random);
        }
    }

    /** Whether the game moves a creature and the ground it could run to is loaded; picking a spot would load it. */
    private static boolean canRun(ServerLevel level, PathfinderMob mob) {
        BlockPos at = mob.blockPosition();
        if (!level.isPositionEntityTicking(at)) {
            return false;
        }
        int reach = FLEE_DISTANCE + 1;
        int maxChunkX = SectionPos.blockToSectionCoord(at.getX() + reach);
        int maxChunkZ = SectionPos.blockToSectionCoord(at.getZ() + reach);
        for (int chunkX = SectionPos.blockToSectionCoord(at.getX() - reach); chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = SectionPos.blockToSectionCoord(at.getZ() - reach); chunkZ <= maxChunkZ; chunkZ++) {
                if (!level.getChunkSource().hasChunk(chunkX, chunkZ)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Starts the quake running out from ground zero. */
    public static void quake(ServerLevel level, Vec3 center) {
        QUAKES.add(level, new Quake(center, level.getGameTime()));
    }

    /** Anything that is not a monster and is free to run: not switched off, not ridden, not told to sit. */
    private static boolean flees(PathfinderMob mob) {
        return !(mob instanceof Enemy) && !mob.isNoAi() && !mob.isVehicle()
            && !(mob instanceof TamableAnimal pet && pet.isOrderedToSit());
    }

    /**
     * Sends a creature a little further from a point, the way vanilla's panic moves it: a mob run by a brain (a
     * villager) is given a walk target, one run by goals (an animal) a path. Now and then it cries out.
     */
    private static void runFrom(PathfinderMob mob, Vec3 from, RandomSource random) {
        Vec3 target = DefaultRandomPos.getPosAway(mob, FLEE_DISTANCE, FLEE_HEIGHT, from);
        if (target == null) {
            return;
        }
        if (mob.getBrain().checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) {
            mob.getBrain().setMemoryWithExpiry(
                MemoryModuleType.WALK_TARGET, new WalkTarget(target, BRAIN_FLEE_SPEED, 1), WALK_TARGET_TICKS);
        } else {
            mob.getNavigation().moveTo(target.x, target.y, target.z, FLEE_SPEED);
        }
        if (random.nextFloat() < CRY_CHANCE) {
            mob.playAmbientSound();
        }
    }

    /**
     * What the quake throws: everything loose or alive except players, who feel it on their screens, passengers,
     * whose vehicle is thrown instead, the dead and dying, things that hang on walls, things in flight, and the
     * invisible helpers maps and command setups rely on. A mob switched off is scenery, and stays where it was put.
     */
    private static boolean isShaken(Entity entity) {
        if (entity instanceof Player || entity.isPassenger() || !entity.isAlive()) {
            return false;
        }
        if (entity instanceof HangingEntity || entity instanceof Projectile || entity instanceof LightningBolt) {
            return false;
        }
        if (entity instanceof Marker || entity instanceof Display || entity instanceof Interaction) {
            return false;
        }
        return !(entity instanceof Mob mob && mob.isNoAi());
    }

    private static double horizontalDistance(Entity entity, Vec3 center) {
        return Math.hypot(entity.getX() - center.x, entity.getZ() - center.z);
    }

    /** The level direction from a point to an entity, or any direction at all for one standing right on it. */
    private static Vec3 awayFrom(Entity entity, Vec3 from, RandomSource random) {
        double dx = entity.getX() - from.x;
        double dz = entity.getZ() - from.z;
        double length = Math.hypot(dx, dz);
        if (length < 1.0E-3) {
            double angle = random.nextDouble() * Mth.TWO_PI;
            return new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
        }
        return new Vec3(dx / length, 0.0, dz / length);
    }

    /** The level's quakes still running, for {@link BlastSavedData}. */
    public static ListTag save(ServerLevel level) {
        ListTag list = new ListTag();
        for (Quake quake : QUAKES.in(level)) {
            CompoundTag tag = new CompoundTag();
            tag.putDouble("x", quake.center.x);
            tag.putDouble("y", quake.center.y);
            tag.putDouble("z", quake.center.z);
            tag.putLong("started", quake.started);
            list.add(tag);
        }
        return list;
    }

    public static void load(ServerLevel level, List<CompoundTag> list) {
        for (CompoundTag tag : list) {
            Vec3 center = new Vec3(Nbt.getDouble(tag, "x"), Nbt.getDouble(tag, "y"), Nbt.getDouble(tag, "z"));
            QUAKES.add(level, new Quake(center, Nbt.getLong(tag, "started")));
        }
    }
}
