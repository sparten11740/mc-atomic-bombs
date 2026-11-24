package dev.atomicbombs.entity;

import dev.atomicbombs.block.SeekerMode;
import dev.atomicbombs.block.SeekerTarget;
import dev.atomicbombs.detonation.NukeDetonation;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.registry.ModBlocks;
import dev.atomicbombs.registry.ModEntities;
import dev.atomicbombs.util.Interactions;
import java.util.Comparator;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
//? if >=1.21.2
/*import net.minecraft.world.entity.EntitySpawnReason;*/
//? if >=1.21.6 {
/*import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
*///?}

/**
 * An armed Fat Man Seeker: a small bomb that hunts players, mobs or both, by bouncing ({@link BounceMotor}) or
 * burrowing ({@link BurrowMotor}). What both modes share lives here.
 *
 * <p>It beeps through a five-second arming delay, so whoever armed it can get away, then locks on to the nearest valid
 * target within {@link #SEARCH_RADIUS} blocks. It tracks that target's velocity so the motors can lead it, and beeps
 * faster and higher the closer it gets.
 *
 * <p>Once any valid target (whoever armed it included) is within {@link #VICINITY} blocks, it finishes any hop or
 * fall, stops dead on the ground and counts down for {@link #COUNTDOWN_TICKS}. It goes off if a target is still that
 * close at the end; the moment none is, it gives up the countdown, sits still for {@link #RECOVER_TICKS} and takes up
 * the chase again.
 *
 * <p>It goes off wherever it is {@link #LIFETIME_TICKS} after arming, unless self-destruct was switched off on its
 * panel, when it hunts until it finds a target. Sneak-using it while it is above ground defuses it. Its blast is the
 * smallest Fat Man's and never brings the storm the full-size bomb does.
 */
public class SeekerBomb extends Entity {
    /** The smallest Fat Man blast there is (a crater of about 15 blocks), and no storm afterwards. */
    public static final NukeSettings BLAST = NukeSettings.DEFAULT.withYield(NukeSettings.MIN_YIELD).withStorm(false);

    /** What it hunts, as a SeekerTarget mask. */
    private static final EntityDataAccessor<Byte> DATA_TARGET =
        SynchedEntityData.defineId(SeekerBomb.class, EntityDataSerializers.BYTE);
    /** How it moves, as a SeekerMode ordinal; synced so the client draws the burrower with its drill. */
    private static final EntityDataAccessor<Byte> DATA_MODE =
        SynchedEntityData.defineId(SeekerBomb.class, EntityDataSerializers.BYTE);

    /** How far away, in blocks, it can lock on to a target, and keep it locked. */
    private static final double SEARCH_RADIUS = 50.0;
    /** How close a target has to stay, for the whole countdown, to set it off. */
    private static final double VICINITY = 3.0;
    /** How long it counts down with a target close before it goes off: a second. */
    private static final int COUNTDOWN_TICKS = 20;
    /** The share of its pitch a resting seeker keeps each tick as it tips level. */
    static final float LEVELING = 0.7F;
    /** The pause after a cancelled countdown before it chases again. */
    private static final int RECOVER_TICKS = 40;
    /** The delay after arming before it hunts: five seconds for whoever armed it to get away. */
    private static final int ARMING_TICKS = 100;
    /** How long after arming it self-destructs, if it does: a minute. */
    private static final int LIFETIME_TICKS = 20 * 60;
    /** How often, in ticks, it looks for a new target while it has none; searching the area is not cheap. */
    private static final int SCAN_INTERVAL = 5;
    /** How quickly the target velocity estimate follows the target's actual motion. */
    private static final double VELOCITY_SMOOTHING = 0.3;
    /** How much faster it falls each tick, as a falling block does; the motors' hops and drops use it too. */
    static final double GRAVITY = 0.08;
    /** How long it stays squashed after a landing, on the client. */
    private static final int SQUASH_TICKS = 5;

    /** Ticks left of the arming delay. */
    private int armingTicks = ARMING_TICKS;
    /** Ticks left before it self-destructs; only counts down while self-destruct is on. */
    private int lifeTicks = LIFETIME_TICKS;
    /** Whether it blows when its lifetime runs out; without, it hunts for ever. */
    private boolean selfDestruct = true;
    /** What moves it in its mode; made when the hunt starts, and again after a reload. */
    @Nullable
    private SeekerMotor motor;
    /** Its falling speed while it settles to the ground, holding still. */
    private double settle;
    /** Ticks left on the detonation countdown; 0 while it is not counting down. */
    private int countdown;
    /** Ticks left of the pause after a cancelled countdown. */
    private int recoverTicks;
    /** Ticks until the next proximity beep. */
    private int beepCountdown;

    /** The target it is locked on to, by id, so the lock holds while the target is in range. */
    @Nullable
    private UUID lockedTarget;
    /** The target this tick, or null while there is none in range. */
    @Nullable
    private LivingEntity target;
    /** Where the target was last tick, to measure its velocity; null right after a new lock. */
    @Nullable
    private Vec3 lastTargetPos;
    /** The target's smoothed velocity in blocks per tick, which the motors lead it by. */
    private Vec3 targetVelocity = Vec3.ZERO;

    // Client only: the squash when it lands, worked out from its motion since the server does not send it.
    /** How far it moved up or down last tick, on the client; a fall turning into a rise is a landing. */
    private double lastClientDy;
    /** Ticks left of the squash from its last landing, on the client. */
    private int squashTicks;

    /** The entity as the game creates it; {@link #activate} arms a seeker from its block. */
    public SeekerBomb(EntityType<? extends SeekerBomb> type, Level level) {
        super(type, level);
    }

    /** Turns an idle seeker block into a live one. */
    public static void activate(ServerLevel level, BlockPos pos, Direction facing, SeekerTarget target, SeekerMode mode, boolean selfDestruct) {
        //? if >=1.21.2 {
        /*SeekerBomb bomb = ModEntities.SEEKER.get().create(level, EntitySpawnReason.TRIGGERED);
        *///?} else {
        SeekerBomb bomb = ModEntities.SEEKER.get().create(level);
        //?}
        if (bomb == null) {
            return;
        }
        level.removeBlock(pos, false);
        bomb.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, facing.toYRot(), 0.0F);
        bomb.entityData.set(DATA_TARGET, (byte) target.mask());
        bomb.entityData.set(DATA_MODE, (byte) mode.ordinal());
        bomb.selfDestruct = selfDestruct;
        level.addFreshEntity(bomb);
        level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.8F, 1.6F);
    }

    /** What it hunts. */
    public SeekerTarget getTarget() {
        return new SeekerTarget(entityData.get(DATA_TARGET));
    }

    /** How it moves. */
    public SeekerMode getMode() {
        return SeekerMode.byOrdinal(entityData.get(DATA_MODE));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_TARGET, (byte) 0);
        builder.define(DATA_MODE, (byte) 0);
    }

    //? if >=1.21.6 {
    /*@Override
    protected void readAdditionalSaveData(ValueInput input) {
        entityData.set(DATA_TARGET, (byte) new SeekerTarget(input.getIntOr("targets", 0)).mask());
        // The mode by name, or by its place in the list for a seeker saved before the name was.
        entityData.set(DATA_MODE, (byte) SeekerMode.byName(input.getStringOr("modeName", ""),
            SeekerMode.byOrdinal(input.getIntOr("mode", 0))).ordinal());
        armingTicks = input.getIntOr("arming", 0);
        lifeTicks = input.getIntOr("life", LIFETIME_TICKS);
        selfDestruct = input.getBooleanOr("selfDestruct", true);
        // A reloaded seeker starts its motor afresh: a buried burrower simply carries on tunnelling.
        motor = null;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        output.putInt("targets", getTarget().mask());
        output.putString("modeName", getMode().getSerializedName());
        output.putInt("arming", armingTicks);
        output.putInt("life", lifeTicks);
        output.putBoolean("selfDestruct", selfDestruct);
    }
    *///?} else {
    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(DATA_TARGET, (byte) new SeekerTarget(tag.getInt("targets")).mask());
        // The mode by name, or by its place in the list for a seeker saved before the name was.
        entityData.set(DATA_MODE, (byte) SeekerMode.byName(tag.getString("modeName"), SeekerMode.byOrdinal(tag.getInt("mode"))).ordinal());
        armingTicks = tag.getInt("arming");
        lifeTicks = tag.contains("life") ? tag.getInt("life") : LIFETIME_TICKS;
        selfDestruct = !tag.contains("selfDestruct") || tag.getBoolean("selfDestruct");
        // A reloaded seeker starts its motor afresh: a buried burrower simply carries on tunnelling.
        motor = null;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("targets", getTarget().mask());
        tag.putString("modeName", getMode().getSerializedName());
        tag.putInt("arming", armingTicks);
        tag.putInt("life", lifeTicks);
        tag.putBoolean("selfDestruct", selfDestruct);
    }
    //?}

    /** It can be aimed at, to defuse it, except while it is underground. */
    @Override
    public boolean isPickable() {
        return !noPhysics;
    }

    /** The seeker item, which defusing it also hands back. */
    @Override
    public ItemStack getPickResult() {
        return new ItemStack(ModBlocks.NUKE_SEEKER_ITEM.get());
    }

    /** Sneak-use defuses it (and hands the seeker back); anything else does nothing. */
    @Override
    //? if >=26.1 {
    /*public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
    *///?} else {
    public InteractionResult interact(Player player, InteractionHand hand) {
    //?}
        if (!player.isSecondaryUseActive() || noPhysics) {
            return InteractionResult.PASS;
        }
        if (level() instanceof ServerLevel level && !isRemoved()) {
            level.playSound(null, this, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.8F, 1.4F);
            if (!player.isCreative()) {
                //? if >=1.21.2 {
                /*spawnAtLocation(level, getPickResult());
                *///?} else {
                spawnAtLocation(getPickResult());
                //?}
            }
            discard();
        }
        return Interactions.success(level());
    }

    /** Only an explosion harms it, and sets it off. */
    @Override
    //? if >=1.21.2 {
    /*public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (!isRemoved() && source.is(DamageTypeTags.IS_EXPLOSION)) {
    *///?} else {
    public boolean hurt(DamageSource source, float amount) {
        if (level() instanceof ServerLevel level && !isRemoved() && source.is(DamageTypeTags.IS_EXPLOSION)) {
    //?}
            // Sympathetic detonation, like the full-size bomb.
            detonate(level);
            return true;
        }
        return false;
    }

    /** Arms, hunts, counts down or goes off on the server; on the client, only works out its squash. */
    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            tickSquash();
            return;
        }
        if (armingTicks > 0) {
            if (armingTicks % 20 == 0) {
                level.playSound(null, this, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.BLOCKS, 0.8F, 0.9F);
            }
            armingTicks--;
            settle();
            return;
        }
        if (selfDestruct && --lifeTicks <= 0) {
            detonate(level);
            return;
        }
        if (motor == null) {
            motor = getMode().newMotor();
        }
        track(level);
        // A countdown only starts once it is down: a hop or a fall finishes first, so it never drops out of the air.
        boolean near = motor.canDetonate() && (countdown > 0 || onGround())
            && !level.getEntities(this, getBoundingBox().inflate(VICINITY), getTarget()::matches).isEmpty();
        if (near) {
            countDown(level);
            return;
        }
        if (countdown > 0) {
            // Everyone got clear: stand down and chase again.
            countdown = 0;
            recoverTicks = RECOVER_TICKS;
            level.playSound(null, this, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.7F, 1.6F);
        }
        if (recoverTicks > 0) {
            // Getting its bearings back; a target that steps close again restarts the countdown above.
            recoverTicks--;
            settle();
            return;
        }
        beep(level);
        motor.tick(this, level);
    }

    // --- targeting --------------------------------------------------------------------------------------------

    /** The target this tick, or null while there is none in range. */
    @Nullable
    LivingEntity target() {
        return target;
    }

    /** Where the target will be after the given number of ticks if it keeps moving as it has been. */
    Vec3 predict(LivingEntity target, int ticks) {
        return target.position().add(targetVelocity.x * ticks, 0.0, targetVelocity.z * ticks);
    }

    /** Keeps the lock on its target while it stays valid and in range, otherwise looks for the nearest one. */
    private void track(ServerLevel level) {
        SeekerTarget kind = getTarget();
        LivingEntity current = lockedTarget != null && level.getEntity(lockedTarget) instanceof LivingEntity locked
            && kind.matches(locked) && locked.distanceToSqr(this) <= SEARCH_RADIUS * SEARCH_RADIUS ? locked : null;
        if (current == null && tickCount % SCAN_INTERVAL == 0) {
            double limit = SEARCH_RADIUS * SEARCH_RADIUS;
            current = level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(SEARCH_RADIUS),
                    entity -> kind.matches(entity) && entity.distanceToSqr(this) <= limit)
                .stream()
                .min(Comparator.comparingDouble(entity -> entity.distanceToSqr(this)))
                .orElse(null);
        }
        if (current != target) {
            lastTargetPos = null;
            targetVelocity = Vec3.ZERO;
        }
        target = current;
        lockedTarget = current != null ? current.getUUID() : null;
        if (current != null) {
            // Players move on their own clients, so their server-side delta movement is useless: measure it.
            if (lastTargetPos != null) {
                targetVelocity = targetVelocity.lerp(current.position().subtract(lastTargetPos), VELOCITY_SMOOTHING);
            }
            lastTargetPos = current.position();
        }
    }

    /** Proximity beeps: once a second at the edge of its range, several times a second up close, rising in pitch. */
    private void beep(ServerLevel level) {
        if (target == null || --beepCountdown > 0) {
            return;
        }
        double closeness = 1.0 - Math.min(1.0, distanceTo(target) / SEARCH_RADIUS);
        beepCountdown = Mth.clamp((int) Math.round(20 * (1.0 - closeness)), 3, 20);
        level.playSound(null, this, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.9F, 1.0F + (float) closeness);
    }

    /** A target is close: hold still (only settling to the ground) and count down, beeping fast and rising. */
    private void countDown(ServerLevel level) {
        if (countdown == 0) {
            countdown = COUNTDOWN_TICKS;
            recoverTicks = 0;
            motor.reset();
            level.playSound(null, this, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 1.0F, 1.2F);
        }
        if (countdown % 4 == 0) {
            float progress = 1.0F - countdown / (float) COUNTDOWN_TICKS;
            level.playSound(null, this, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 1.0F, 1.2F + progress * 0.8F);
        }
        if (--countdown <= 0) {
            detonate(level);
            return;
        }
        settle();
    }

    /** Falls straight down until it rests on something, tipping level; no other movement. */
    private void settle() {
        if (noPhysics) {
            return;
        }
        levelOut(LEVELING);
        settle = fall(settle);
    }

    /** Drops it one tick straight down under gravity from a falling speed, onto whatever is below; the new speed. */
    double fall(double speed) {
        double next = onGround() ? 0.0 : speed - GRAVITY;
        move(MoverType.SELF, new Vec3(0.0, next, 0.0));
        return next;
    }

    /** Tips the nose toward level, keeping the given share of its pitch. */
    void levelOut(float keep) {
        setXRot(getXRot() * keep);
    }

    /** Goes off where it is, as when it reaches its target or another blast catches it. */
    public void detonateNow(ServerLevel level) {
        detonate(level);
    }

    /** Removes the seeker and sets off its blast just above where it sits. */
    private void detonate(ServerLevel level) {
        Vec3 at = position().add(0.0, 0.3, 0.0);
        discard();
        NukeDetonation.detonate(level, at, BLAST);
    }

    // --- client -----------------------------------------------------------------------------------------------

    /** Starts the squash when it lands, which shows as a fall turning into a rise. */
    private void tickSquash() {
        double dy = getY() - yo;
        if (lastClientDy < -0.05 && dy > 0.05) {
            squashTicks = SQUASH_TICKS;
        } else if (squashTicks > 0) {
            squashTicks--;
        }
        lastClientDy = dy;
    }

    /** 0..1: how flattened it is from its last landing, for the renderer. */
    public float squash(float partialTick) {
        return Math.max(0.0F, (squashTicks - partialTick) / SQUASH_TICKS);
    }
}
