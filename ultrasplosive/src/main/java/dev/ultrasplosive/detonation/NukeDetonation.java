package dev.ultrasplosive.detonation;

import dev.ultrasplosive.block.NukeBlock;
import dev.ultrasplosive.detonation.blast.BlastAftereffects;
import dev.ultrasplosive.detonation.blast.BlastDebris;
import dev.ultrasplosive.detonation.blast.BlastEffects;
import dev.ultrasplosive.detonation.blast.MushroomCloud;
import dev.ultrasplosive.detonation.terrain.BlastFires;
import dev.ultrasplosive.detonation.terrain.CraterDestruction;
import dev.ultrasplosive.detonation.terrain.Tsunami;
import dev.ultrasplosive.network.BlastGloomPayload;
import dev.ultrasplosive.radiation.FalloutGeiger;
import dev.ultrasplosive.registry.ModSounds;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** Kicks off every part of a nuclear detonation at a point, sized by the given settings. */
public final class NukeDetonation {
    private static final float BASE_EXPLOSION_POWER = 12.0F;
    private static final double GLOOM_SEND_RADIUS = 360.0;
    /** Other nukes within this radius (the crater and a margin) detonate sympathetically. */
    private static final double CHAIN_RADIUS = 72.0;
    private static final int GLOOM_BASE_TICKS = 20 * 90;
    private static final int GLOOM_PER_YIELD_TICKS = 20 * 30;
    private static final int STORM_BASE_TICKS = 20 * 120;
    private static final int STORM_PER_YIELD_TICKS = 20 * 60;
    /**
     * The storm is not there the instant the bomb goes off: it gathers once the cloud has climbed to its full
     * height, and vanilla then fades the rain in over a few seconds.
     */
    private static final int STORM_DELAY_TICKS = 20 * 30;
    private static final LevelTasks<PendingStorm> STORMS = LevelTasks.concurrent(Integer.MAX_VALUE);
    private static final LevelTasks<Gloom> GLOOMS = LevelTasks.concurrent(Integer.MAX_VALUE);
    /**
     * Bombs set off by another blast. Each is consumed at once (its blocks are gone) but its own detonation waits
     * for a later tick, one per tick: a field of bombs then goes off as a rapid ripple instead of every blast
     * running inside the one before it, which froze the server and could overflow the stack.
     */
    private static final LevelTasks<Queued> QUEUED = LevelTasks.queued();
    private static boolean detonating;

    private record Queued(Vec3 center, NukeSettings settings) implements LevelTasks.Task {
        @Override
        public boolean tick(ServerLevel level) {
            detonate(level, center, settings);
            return true;
        }
    }

    /**
     * The gloom under the cloud, as the server tracks it so that players who were not there for the blast still
     * see it: anyone who comes within reach, logs back in or returns from another dimension is told about it,
     * with whatever of its duration is left.
     */
    private static final class Gloom implements LevelTasks.Task {
        private final Vec3 center;
        private final double yield;
        private final long started;
        private final int duration;
        private final Set<ServerPlayer> informed = Collections.newSetFromMap(new IdentityHashMap<>());

        private Gloom(Vec3 center, double yield, long started, int duration) {
            this.center = center;
            this.yield = yield;
            this.started = started;
            this.duration = duration;
        }

        @Override
        public boolean tick(ServerLevel level) {
            long elapsed = level.getGameTime() - started;
            if (elapsed >= duration) {
                return true;
            }
            if (elapsed % 20 == 0) {
                informNearby(level);
            }
            return false;
        }

        private void informNearby(ServerLevel level) {
            // A player who left the level lost the gloom on their client; forgetting them gets it resent on return.
            informed.removeIf(player -> player.isRemoved() || player.level() != level);
            int remaining = (int) (duration - (level.getGameTime() - started));
            double reach = yield * GLOOM_SEND_RADIUS;
            for (ServerPlayer player : level.players()) {
                if (player.position().distanceToSqr(center) <= reach * reach && informed.add(player)) {
                    PacketDistributor.sendToPlayer(player, new BlastGloomPayload(center.x, center.y, center.z, (float) yield, remaining));
                }
            }
        }
    }

    private record PendingStorm(long dueGameTime, int durationTicks) implements LevelTasks.Task {
        @Override
        public boolean tick(ServerLevel level) {
            if (level.getGameTime() < dueGameTime) {
                return false;
            }
            level.setWeatherParameters(0, durationTicks, true, true);
            return true;
        }
    }

    private NukeDetonation() {
    }

    /** Chained bombs and storms still due, for {@link BlastSavedData}. */
    static CompoundTag save(ServerLevel level) {
        ListTag queued = new ListTag();
        for (Queued bomb : QUEUED.in(level)) {
            CompoundTag tag = new CompoundTag();
            tag.putDouble("x", bomb.center().x);
            tag.putDouble("y", bomb.center().y);
            tag.putDouble("z", bomb.center().z);
            tag.put("settings", bomb.settings().save(new CompoundTag()));
            queued.add(tag);
        }
        ListTag storms = new ListTag();
        for (PendingStorm storm : STORMS.in(level)) {
            CompoundTag tag = new CompoundTag();
            tag.putLong("due", storm.dueGameTime());
            tag.putInt("duration", storm.durationTicks());
            storms.add(tag);
        }
        ListTag glooms = new ListTag();
        for (Gloom gloom : GLOOMS.in(level)) {
            CompoundTag tag = new CompoundTag();
            tag.putDouble("x", gloom.center.x);
            tag.putDouble("y", gloom.center.y);
            tag.putDouble("z", gloom.center.z);
            tag.putDouble("yield", gloom.yield);
            tag.putLong("started", gloom.started);
            tag.putInt("duration", gloom.duration);
            glooms.add(tag);
        }
        CompoundTag tag = new CompoundTag();
        tag.put("queued", queued);
        tag.put("storms", storms);
        tag.put("glooms", glooms);
        return tag;
    }

    static void load(ServerLevel level, CompoundTag tag) {
        ListTag queued = tag.getList("queued", Tag.TAG_COMPOUND);
        for (int i = 0; i < queued.size(); i++) {
            CompoundTag bomb = queued.getCompound(i);
            QUEUED.add(level, new Queued(new Vec3(bomb.getDouble("x"), bomb.getDouble("y"), bomb.getDouble("z")),
                NukeSettings.load(bomb.getCompound("settings"))));
        }
        ListTag storms = tag.getList("storms", Tag.TAG_COMPOUND);
        for (int i = 0; i < storms.size(); i++) {
            CompoundTag storm = storms.getCompound(i);
            STORMS.add(level, new PendingStorm(storm.getLong("due"), storm.getInt("duration")));
        }
        ListTag glooms = tag.getList("glooms", Tag.TAG_COMPOUND);
        for (int i = 0; i < glooms.size(); i++) {
            CompoundTag gloom = glooms.getCompound(i);
            GLOOMS.add(level, new Gloom(new Vec3(gloom.getDouble("x"), gloom.getDouble("y"), gloom.getDouble("z")),
                gloom.getDouble("yield"), gloom.getLong("started"), gloom.getInt("duration")));
        }
    }

    public static void detonate(ServerLevel level, Vec3 center, NukeSettings settings) {
        if (detonating) {
            QUEUED.add(level, new Queued(center, settings));
            return;
        }
        detonating = true;
        try {
            run(level, center, settings);
        } finally {
            detonating = false;
        }
    }

    private static void run(ServerLevel level, Vec3 center, NukeSettings settings) {
        BlastEnvironment environment = BlastEnvironment.measure(level, center, settings);
        BlastEffects.trigger(level, center, settings);
        // What a vanilla explosion would add: the burst, the bang and the vibration sculk sensors pick up. A real
        // level.explode() casts some 1,350 block rays even when it breaks nothing; the damage is dealt below.
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y, center.z, 1, 0, 0, 0, 0);
        level.playSound(null, center.x, center.y, center.z, ModSounds.NUKE_BLAST, SoundSource.BLOCKS, 4.0F,
            (1.0F + (level.random.nextFloat() - level.random.nextFloat()) * 0.2F) * 0.7F);
        level.gameEvent(null, GameEvent.EXPLODE, center);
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
        MushroomCloud.start(level, center, settings, environment);
        FalloutGeiger.start(level, center, settings);
        darkenSky(level, center, settings);
        chainReaction(level, center, settings);
        if (environment.wet()) {
            // The sea around ground zero flashes to steam, and the displaced water races outward as a wave.
            level.playSound(null, center.x, center.y, center.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 6.0F, 0.5F);
            level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 6.0F, 0.6F);
        }
        if (environment.submerged()) {
            // Only a burst under the surface displaces enough water to send a wave out.
            Tsunami.start(level, center, settings, environment);
        }
    }

    /**
     * Everything inside the fireball is gone; just beyond it the blast hurts like a vanilla explosion would, and
     * everything living within the thermal pulse burns.
     */
    private static void vaporizeAndIgnite(ServerLevel level, Vec3 center, NukeSettings settings) {
        double fireball = settings.scale(BlastScale.FIREBALL_RADIUS);
        double thermal = settings.scale((double) BlastScale.THERMAL_RADIUS);
        // The blast's own reach grows gently with yield, as the vanilla explosion it replaces did (twice its power).
        double blast = 2.0 * BASE_EXPLOSION_POWER * Math.sqrt(settings.yield());
        AABB reach = new AABB(center, center).inflate(thermal);
        for (Entity entity : level.getEntities((Entity) null, reach, e -> !(e instanceof LightningBolt))) {
            double distance = entity.position().distanceTo(center);
            if (distance <= fireball) {
                if (entity instanceof LivingEntity living) {
                    if (!living.hurt(level.damageSources().explosion(null, null), 1000.0F)) {
                        continue;
                    }
                } else if (!(entity instanceof Player) && !isTechnical(entity)) {
                    entity.discard();
                }
                level.sendParticles(ParticleTypes.LARGE_SMOKE, entity.getX(), entity.getY(0.5), entity.getZ(),
                    16, 0.4, 0.6, 0.4, 0.02);
            } else if (distance <= blast && entity instanceof LivingEntity living) {
                // Vanilla's explosion damage curve, without its line-of-sight exposure term.
                double impact = 1.0 - distance / blast;
                living.hurt(level.damageSources().explosion(null, null), (float) ((impact * impact + impact) / 2.0 * 7.0 * blast + 1.0));
                living.igniteForSeconds((float) (4.0 + 8.0 * (1.0 - distance / thermal)));
            } else if (distance <= thermal && entity instanceof LivingEntity living) {
                float seconds = (float) (4.0 + 8.0 * (1.0 - distance / thermal));
                living.igniteForSeconds(seconds);
            }
        }
    }

    /** Invisible helper entities that maps and command setups rely on; the fireball is not meant to wipe those. */
    private static boolean isTechnical(Entity entity) {
        return entity instanceof Marker || entity instanceof Display || entity instanceof Interaction;
    }

    /**
     * Any other nuke inside the crater zone goes off with this one. Only chunk sections whose palette can hold a
     * nuke block are searched, so this is cheap even for the largest yields.
     */
    private static void chainReaction(ServerLevel level, Vec3 center, NukeSettings settings) {
        double reach = settings.scale(CHAIN_RADIUS);
        List<BlockPos> found = new ArrayList<>();
        int chunkX0 = SectionPos.blockToSectionCoord((int) Math.floor(center.x - reach));
        int chunkX1 = SectionPos.blockToSectionCoord((int) Math.floor(center.x + reach));
        int chunkZ0 = SectionPos.blockToSectionCoord((int) Math.floor(center.z - reach));
        int chunkZ1 = SectionPos.blockToSectionCoord((int) Math.floor(center.z + reach));
        for (int chunkX = chunkX0; chunkX <= chunkX1; chunkX++) {
            for (int chunkZ = chunkZ0; chunkZ <= chunkZ1; chunkZ++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk != null) {
                    collectNukes(chunk, center, reach, found);
                }
            }
        }
        // Each bomb removes its own sixteen blocks as it is set off, so later entries for the same bomb find air
        // and skip; its blast is queued (see QUEUED) rather than run inside this one.
        for (BlockPos pos : found) {
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof NukeBlock nuke) {
                nuke.detonateNow(level, pos, state);
            }
        }
    }

    /** Adds every nuke block in a chunk that lies within reach of the centre. */
    private static void collectNukes(LevelChunk chunk, Vec3 center, double reach, List<BlockPos> found) {
        for (int index = 0; index < chunk.getSectionsCount(); index++) {
            LevelChunkSection section = chunk.getSection(index);
            if (section.hasOnlyAir() || !section.maybeHas(state -> state.getBlock() instanceof NukeBlock)) {
                continue;
            }
            int baseY = chunk.getSectionYFromSectionIndex(index) << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (!(section.getBlockState(x, y, z).getBlock() instanceof NukeBlock)) {
                            continue;
                        }
                        BlockPos pos = chunk.getPos().getBlockAt(x, baseY + y, z);
                        if (pos.getCenter().distanceToSqr(center) <= reach * reach) {
                            found.add(pos);
                        }
                    }
                }
            }
        }
    }

    /** The cloud blots out the sun: clients dim the world around ground zero, and a storm rolls in after a while. */
    private static void darkenSky(ServerLevel level, Vec3 center, NukeSettings settings) {
        int duration = (int) (GLOOM_BASE_TICKS + GLOOM_PER_YIELD_TICKS * settings.yield());
        Gloom gloom = new Gloom(center, settings.yield(), level.getGameTime(), duration);
        gloom.informNearby(level);
        GLOOMS.add(level, gloom);
        if (settings.storm()) {
            int storm = (int) (STORM_BASE_TICKS + STORM_PER_YIELD_TICKS * settings.yield());
            STORMS.add(level, new PendingStorm(level.getGameTime() + STORM_DELAY_TICKS, storm));
        }
    }
}
