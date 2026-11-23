package dev.atomicbombs.detonation;

import dev.atomicbombs.network.NuclearWinterPayload;
import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.util.ClientClock;
import dev.atomicbombs.util.Nbt;
import java.util.HashSet;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
//? if >=1.21.2
/*import net.minecraft.world.entity.ConversionParams;*/
//? if >=26.2 {
/*import net.minecraft.world.entity.EntityTypes;
*///?} else {
import net.minecraft.world.entity.EntityType;
//?}
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Sundial's nuclear winter: the soot it threw up blots out the sun for good. Over a minute and a half the sky goes
 * black, and from then on it never stops snowing, in every biome that has weather at all, the snow piling deeper day by
 * day; open water freezes, crops die in the fields, and anything left out under the sky slowly freezes to death unless
 * it wears leather or stands by a fire: players go hungry in the cold, and skeletons freeze into strays. No bed skips
 * the night (on 1.21.1 ServerPlayerMixin sees to that, later the bed rule attribute). It lasts until someone runs
 * {@code /weather clear}, the one thing that lifts it; then the sky clears over half a minute.
 *
 * <p>The winter belongs to the level Sundial went off in, and is kept in its {@link BlastSavedData}. The server
 * sends its start and end to every player in the level every few seconds, so players who join or come back from
 * another dimension pick it up; each side works out the same strength from those two game times. On every version
 * an overcast of soot closes over the sky in place of the game's own (SootSkyClient). From 1.21.11 the fog, clouds
 * and light follow the winter through the environment attributes (NuclearWinterAttributes); on 1.21.1 the lightmap
 * and fog hooks show it (NuclearWinterClient).
 */
public final class NuclearWinter {
    /** How long the soot takes to cover the sky. */
    private static final int RAMP_IN_TICKS = 20 * 90;
    /** The snow holds off while the cloud climbs, as a Fat Man's storm does. */
    private static final int SNOW_DELAY_TICKS = 20 * 30;
    /** How long the sky takes to clear once lifted. */
    private static final int FADE_OUT_TICKS = 20 * 30;
    /** How often every player in the level is told the winter's state. */
    private static final int SYNC_PERIOD_TICKS = 100;
    /** How long each top-up of the endless snowfall lasts; it is topped up well before it runs out. */
    private static final int SNOW_TICKS = 20 * 60 * 20;
    /** How often the cold reaches into living things, and how much colder they get each time. */
    private static final int FREEZE_PERIOD_TICKS = 20;
    private static final int FREEZE_STEP = 60;
    /** Mobs further from every player than this are left alone: the cold only works where someone can see it. */
    private static final double FREEZE_REACH = 48.0;
    /** A fire within this many blocks keeps a player warm. */
    private static final int HEAT_REACH = 3;
    /** Columns per player per tick checked for crops to kill, within this many blocks. */
    private static final int CROP_CHECKS_PER_TICK = 12;
    private static final int CROP_REACH = 64;
    /** The snow piles up by this many layers (an eighth of a block each) a day, up to MAX_SNOW_LAYERS. */
    private static final int SNOW_LAYERS_PER_DAY = 2;
    private static final int MAX_SNOW_LAYERS = 16;
    /** Columns per player per tick where the snow gets deeper, within this many blocks. */
    private static final int SNOW_CHECKS_PER_TICK = 6;
    private static final int SNOW_REACH = 48;
    private static final int DAY_TICKS = 24000;
    /** Food exhaustion each FREEZE_PERIOD_TICKS for a player out in the cold: about three times walking's. */
    private static final float COLD_EXHAUSTION = 0.15F;
    private static final LevelTasks<Winter> WINTERS = LevelTasks.concurrent(1);

    /** Whether it snows everywhere right now, on the server; read by BiomeMixin, which has no level to ask. */
    private static volatile boolean serverSnowing;
    /** The winter as the client last heard of it, in the client's level; 0 for none. */
    @Nullable
    private static Level clientLevel;
    private static long clientStarted;
    private static long clientEnded;

    private NuclearWinter() {
    }

    /** One level's winter: when it began, and when it was lifted (0 while it lasts). */
    private static final class Winter implements LevelTasks.Task {
        private long started;
        private long ended;

        private Winter(long started, long ended) {
            this.started = started;
            this.ended = ended;
        }

        @Override
        public boolean tick(ServerLevel level) {
            long now = level.getGameTime();
            long age = now - started;
            if (age == SNOW_DELAY_TICKS && ended == 0) {
                // A /weather clear from before the blast must not lift the winter as soon as it starts.
                setSnowing(level);
            }
            if (ended == 0 && age >= SNOW_DELAY_TICKS) {
                if (clearWeatherTime(level) > 0) {
                    // Someone ran /weather clear: the one thing that lifts it.
                    ended = now;
                    sync(level);
                } else {
                    keepSnowing(level);
                }
            }
            serverSnowing = ended == 0 && age >= SNOW_DELAY_TICKS;
            float strength = strength(started, ended, now);
            if (ended == 0 && strength > 0.5F) {
                RandomSource random = level.getRandom();
                int day = (int) ((now - started) / DAY_TICKS);
                for (ServerPlayer player : level.players()) {
                    killCrops(level, player.blockPosition(), random);
                    pileSnow(level, player.blockPosition(), random, day);
                }
                if (now % FREEZE_PERIOD_TICKS == 0) {
                    freeze(level);
                }
            }
            if (now % SYNC_PERIOD_TICKS == 0) {
                sync(level);
            }
            if (ended != 0 && now - ended > FADE_OUT_TICKS) {
                serverSnowing = false;
                return true;
            }
            return false;
        }

        private void sync(ServerLevel level) {
            NuclearWinterPayload payload = new NuclearWinterPayload(started, ended);
            for (ServerPlayer player : level.players()) {
                Platform.sendToPlayer(player, payload);
            }
        }
    }

    /**
     * Starts the winter in a level that has a sky. A winter already running there carries on; one lifted but not yet
     * cleared from the sky starts over.
     */
    public static void start(ServerLevel level) {
        if (!hasSky(level)) {
            return;
        }
        Winter winter = winter(level);
        if (winter != null && winter.ended == 0) {
            return;
        }
        if (winter != null) {
            winter.started = level.getGameTime();
            winter.ended = 0;
        } else {
            winter = new Winter(level.getGameTime(), 0);
            WINTERS.add(level, winter);
        }
        winter.sync(level);
    }

    private static boolean hasSky(Level level) {
        return level.dimensionType().hasSkyLight() && !level.dimensionType().hasCeiling();
    }

    /** 0..1: how far the winter has darkened the sky at a game time. */
    private static float strength(long started, long ended, long now) {
        if (started == 0) {
            return 0.0F;
        }
        float strength = Mth.clamp((now - started) / (float) RAMP_IN_TICKS, 0.0F, 1.0F);
        if (ended != 0) {
            strength *= Mth.clamp(1.0F - (now - ended) / (float) FADE_OUT_TICKS, 0.0F, 1.0F);
        }
        return strength;
    }

    /** The level's winter on the server, lifted or not; null without one. */
    @Nullable
    private static Winter winter(ServerLevel level) {
        for (Winter winter : WINTERS.in(level)) {
            return winter;
        }
        return null;
    }

    /** 0..1: the winter's strength in a level, on either side. */
    public static float strength(Level level) {
        if (level.isClientSide()) {
            return level == clientLevel ? strength(clientStarted, clientEnded, ClientClock.ticks(level)) : 0.0F;
        }
        Winter winter = level instanceof ServerLevel serverLevel ? winter(serverLevel) : null;
        return winter != null ? strength(winter.started, winter.ended, level.getGameTime()) : 0.0F;
    }

    /**
     * 0..1: how much of the sky the soot covers in a level, on either side. It follows the winter's strength but
     * front-loaded, as smoke spreading out from the cloud: most of the sky within the first minute, all of it once
     * the winter has set in, and it clears with the winter when lifted. The soot sky (SootSkyClient) and the
     * fading of the game's own clouds follow it.
     */
    public static float skyCover(Level level) {
        float clear = 1.0F - strength(level);
        return 1.0F - clear * clear;
    }

    /** Game ticks since the winter in a level began, on either side; -1 without one, or once it has been lifted. */
    public static long ageTicks(Level level) {
        long started;
        long ended;
        long now;
        if (level.isClientSide()) {
            started = level == clientLevel ? clientStarted : 0;
            ended = clientEnded;
            now = ClientClock.ticks(level);
        } else {
            Winter winter = level instanceof ServerLevel serverLevel ? winter(serverLevel) : null;
            started = winter != null ? winter.started : 0;
            ended = winter != null ? winter.ended : 0;
            now = level.getGameTime();
        }
        return started != 0 && ended == 0 ? now - started : -1;
    }

    /** Whether precipitation falls as snow everywhere: on the server, or in the client's level. */
    public static boolean snowsEverywhere() {
        return serverSnowing || clientLevel != null && clientStarted != 0 && clientEnded == 0;
    }

    /** The server's word on the winter, for the client's level. */
    public static void receive(Level level, NuclearWinterPayload payload) {
        clientLevel = level;
        clientStarted = payload.started();
        clientEnded = payload.ended();
    }

    /** The client left the level the winter was in: whatever it was told no longer applies. */
    public static void forgetClient() {
        clientLevel = null;
        clientStarted = 0;
        clientEnded = 0;
    }

    /** The level the client last heard of a winter in, so the client notices leaving it. */
    @Nullable
    public static Level clientLevel() {
        return clientLevel;
    }

    public static void onServerStopped() {
        serverSnowing = false;
    }

    // Weather lives in the overworld's level data up to 1.21.x and in the server's own saved data from 26.1.
    private static int clearWeatherTime(ServerLevel level) {
        //? if >=26.1 {
        /*return level.getServer().getWeatherData().getClearWeatherTime();
        *///?} else {
        return level.getServer().getWorldData().overworldData().getClearWeatherTime();
        //?}
    }

    private static void setSnowing(ServerLevel level) {
        //? if >=26.1 {
        /*level.getServer().setWeatherParameters(0, SNOW_TICKS, true, false);
        *///?} else {
        level.getServer().overworld().setWeatherParameters(0, SNOW_TICKS, true, false);
        //?}
    }

    /** Tops the snowfall up whenever it stops (a night slept through clears the weather) or runs low. */
    private static void keepSnowing(ServerLevel level) {
        if (!level.isRaining() || level.getGameTime() % (SNOW_TICKS / 2) == 0) {
            setSnowing(level);
        }
    }

    /** A few columns round a player: any crop on top has died of the cold. */
    private static void killCrops(ServerLevel level, BlockPos around, RandomSource random) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < CROP_CHECKS_PER_TICK; i++) {
            int x = around.getX() + random.nextInt(2 * CROP_REACH + 1) - CROP_REACH;
            int z = around.getZ() + random.nextInt(2 * CROP_REACH + 1) - CROP_REACH;
            pos.set(x, around.getY(), z);
            if (!level.isLoaded(pos)) {
                continue;
            }
            pos.setY(level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1);
            BlockState state = level.getBlockState(pos);
            if (state.is(BlockTags.CROPS) && level.canSeeSky(pos.above())) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
    }

    /**
     * Day by day the snow piles deeper: a few columns round a player that are already snowed on get another layer
     * when they are shallower than the day allows, from a quarter block on the first day up to two blocks.
     */
    private static void pileSnow(ServerLevel level, BlockPos around, RandomSource random, int day) {
        int target = Math.min(MAX_SNOW_LAYERS, SNOW_LAYERS_PER_DAY * (day + 1));
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < SNOW_CHECKS_PER_TICK; i++) {
            int x = around.getX() + random.nextInt(2 * SNOW_REACH + 1) - SNOW_REACH;
            int z = around.getZ() + random.nextInt(2 * SNOW_REACH + 1) - SNOW_REACH;
            pos.set(x, around.getY(), z);
            if (!level.isLoaded(pos)) {
                continue;
            }
            pos.setY(level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1);
            BlockState top = level.getBlockState(pos);
            boolean layer = top.is(Blocks.SNOW);
            if (!layer && !top.is(Blocks.SNOW_BLOCK) || !level.canSeeSky(pos.above())) {
                continue;
            }
            int depth = (layer ? top.getValue(SnowLayerBlock.LAYERS) : 8) + 8 * snowBlocksBelow(level, pos);
            if (depth >= target) {
                continue;
            }
            if (layer) {
                int layers = top.getValue(SnowLayerBlock.LAYERS) + 1;
                BlockState deeper = layers == 8 ? Blocks.SNOW_BLOCK.defaultBlockState() : top.setValue(SnowLayerBlock.LAYERS, layers);
                level.setBlock(pos, Block.pushEntitiesUp(top, deeper, level, pos), Block.UPDATE_ALL);
            } else {
                level.setBlock(pos.above(), Blocks.SNOW.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
    }

    /** Snow blocks stacked under a position, counting down to MAX_SNOW_LAYERS' worth. */
    private static int snowBlocksBelow(ServerLevel level, BlockPos pos) {
        int count = 0;
        while (count < MAX_SNOW_LAYERS / 8 && level.getBlockState(pos.below(count + 1)).is(Blocks.SNOW_BLOCK)) {
            count++;
        }
        return count;
    }

    /**
     * Everything living out under the open sky near a player gets colder; once it is frozen through it takes
     * vanilla's freezing damage, and a skeleton freezes into a stray. Leather keeps players and mobs warm (vanilla's
     * canFreeze), and so does a roof, or a fire, campfire or lava close to a player. A player out in the cold also
     * gets hungry fast.
     */
    private static void freeze(ServerLevel level) {
        // Each one once, however many players are near it.
        Set<LivingEntity> exposed = new HashSet<>();
        for (ServerPlayer player : level.players()) {
            AABB around = player.getBoundingBox().inflate(FREEZE_REACH);
            exposed.addAll(level.getEntitiesOfClass(LivingEntity.class, around, LivingEntity::canFreeze));
        }
        for (LivingEntity entity : exposed) {
            if (!level.canSeeSky(BlockPos.containing(entity.getEyePosition())) || entity instanceof Player && nearHeat(level, entity.blockPosition())) {
                continue;
            }
            // The game thaws everything a little every tick, so this keeps it frozen through between steps.
            int frozen = entity.getTicksFrozen() + FREEZE_STEP;
            entity.setTicksFrozen(Math.min(entity.getTicksRequiredToFreeze() + FREEZE_STEP, frozen));
            if (entity instanceof Player player && !player.isCreative()) {
                player.causeFoodExhaustion(COLD_EXHAUSTION);
            }
            if (entity instanceof Skeleton skeleton && skeleton.isFullyFrozen()) {
                //? if >=26.2 {
                /*skeleton.convertTo(EntityTypes.STRAY, ConversionParams.single(skeleton, true, true), stray -> {});
                *///?} else if >=1.21.2 {
                /*skeleton.convertTo(EntityType.STRAY, ConversionParams.single(skeleton, true, true), stray -> {});
                *///?} else {
                skeleton.convertTo(EntityType.STRAY, true);
                //?}
            }
        }
    }

    private static boolean nearHeat(ServerLevel level, BlockPos center) {
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-HEAT_REACH, -1, -HEAT_REACH), center.offset(HEAT_REACH, 2, HEAT_REACH))) {
            BlockState state = level.getBlockState(pos);
            if (state.is(BlockTags.FIRE) || state.is(Blocks.LAVA) || CampfireBlock.isLitCampfire(state)) {
                return true;
            }
        }
        return false;
    }

    /** The level's winter, for BlastSavedData; empty when there is none. */
    public static CompoundTag save(ServerLevel level) {
        CompoundTag tag = new CompoundTag();
        for (Winter winter : WINTERS.in(level)) {
            tag.putLong("started", winter.started);
            tag.putLong("ended", winter.ended);
        }
        return tag;
    }

    public static void load(ServerLevel level, CompoundTag tag) {
        long started = Nbt.getLong(tag, "started");
        if (started != 0) {
            WINTERS.add(level, new Winter(started, Nbt.getLong(tag, "ended")));
        }
    }
}
