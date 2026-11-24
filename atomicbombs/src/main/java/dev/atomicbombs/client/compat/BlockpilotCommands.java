package dev.atomicbombs.client.compat;

import dev.blockpilot.api.Action;
import dev.blockpilot.api.ArgType;
import dev.blockpilot.api.Args;
import dev.blockpilot.api.BlockpilotApi;
import dev.blockpilot.api.CommandContext;
import dev.blockpilot.api.CommandException;
import dev.blockpilot.api.CommandSpec;
import dev.blockpilot.api.Fields;
import dev.blockpilot.api.Position;
import dev.blockpilot.api.Result;
import dev.blockpilot.api.Row;
import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.block.Bomb;
import dev.atomicbombs.block.SeekerMode;
import dev.atomicbombs.block.SundialBlockEntity;
import dev.atomicbombs.detonation.NuclearWinter;
import dev.atomicbombs.detonation.NukeDetonation;
import dev.atomicbombs.detonation.NukeSettings;
import dev.atomicbombs.detonation.SundialDetonation;
import dev.atomicbombs.detonation.blast.BlastAftereffects;
import dev.atomicbombs.detonation.blast.BlastDebris;
import dev.atomicbombs.detonation.blast.MushroomCloud;
import dev.atomicbombs.detonation.terrain.BlastFires;
import dev.atomicbombs.detonation.terrain.CraterDestruction;
import dev.atomicbombs.detonation.terrain.WorldRuin;
import dev.atomicbombs.entity.SeekerBomb;
import dev.atomicbombs.radiation.FalloutGeiger;
import dev.atomicbombs.registry.ModEffects;
import dev.atomicbombs.util.ChunkBlocks;
import dev.atomicbombs.util.WorldBounds;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The {@code atomicbombs:*} commands for Blockpilot, which lets agents and scripts play the game: set off and arm
 * bombs, list them, and wait on a blast's progress. Only loaded when Blockpilot is installed (see
 * AtomicBombsClient), and the only class that names its API. Every command works on the integrated server, in the
 * player's dimension.
 */
public final class BlockpilotCommands {
    public static final String MOD_ID = "blockpilot";
    private static final String GROUP = AtomicBombs.MOD_ID;
    private static final int DEFAULT_RADIUS = 64;
    private static final int MAX_RADIUS = 512;
    private static final int TICKS_PER_DAY = 24000;

    private BlockpilotCommands() {
    }

    public static void register() {
        BlockpilotApi.register(AtomicBombs.MOD_ID, CommandSpec.action("detonate", BlockpilotCommands::detonate)
            .onServer().group(GROUP).arg("pos", ArgType.POSITION)
            .option("yield", "size of the blast, " + NukeSettings.MIN_YIELD + " to " + NukeSettings.MAX_YIELD, ArgType.NUMBER)
            .option("fires", "ignite the surroundings", List.of("on", "off"))
            .option("crater", "dig a crater", List.of("on", "off"))
            .option("storm", "brew a thunderstorm", List.of("on", "off"))
            .option("fallout", "minutes of fallout, 0 for none", ArgType.INT)
            .help("sets off a Fat Man blast at a position, without a bomb or countdown; everything but the position "
                + "defaults to the regular Fat Man")
            .field("at", "where it went off").field("yield", "the size used, after clamping")
            .example("atomicbombs:detonate ~0,0,80 yield=2 storm=off"));
        BlockpilotApi.register(AtomicBombs.MOD_ID, CommandSpec.action("sundial", BlockpilotCommands::sundial)
            .onServer().group(GROUP).arg("pos", ArgType.POSITION)
            .help("sets off Sundial at a position, without a bomb or countdown: the land is ruined for 10,000 blocks "
                + "and the nuclear winter never ends by itself, so use a test world")
            .field("at", "where it went off").example("atomicbombs:sundial ~0,0,300"));
        BlockpilotApi.register(AtomicBombs.MOD_ID, CommandSpec.action("arm", BlockpilotCommands::arm)
            .onServer().group(GROUP).arg("pos", ArgType.POSITION)
            .option("target", "a seeker's prey, by default what its panel is set to", List.of("players", "mobs", "both"))
            .option("mode", "how a seeker travels, by default what its panel is set to",
                Arrays.stream(SeekerMode.values()).map(SeekerMode::getSerializedName).toList())
            .option("self_destruct", "whether a seeker blows a minute after arming or hunts until it finds a target, by default "
                + "what its panel is set to", List.of("on", "off"))
            .option("countdown", "Sundial's countdown in seconds, " + SundialBlockEntity.MIN_COUNTDOWN_SECONDS + " to "
                + SundialBlockEntity.MAX_COUNTDOWN_SECONDS + ", by default what its panel is set to", ArgType.INT)
            .help("starts the countdown of the bomb at a position, any block of it, as its lever or panel does; a "
                + "seeker leaves its block and starts hunting")
            .field("bomb", "the bomb's block id").field("fuse", "seconds left; absent for a seeker")
            .example("atomicbombs:arm 10,64,3"));
        BlockpilotApi.register(AtomicBombs.MOD_ID, CommandSpec.action("disarm", BlockpilotCommands::disarm)
            .onServer().group(GROUP).arg("pos", ArgType.POSITION)
            .help("cancels the countdown of the bomb at a position, any block of it")
            .field("bomb", "the bomb's block id").example("atomicbombs:disarm 10,64,3"));
        BlockpilotApi.register(AtomicBombs.MOD_ID, CommandSpec.query("bombs", BlockpilotCommands::bombs)
            .onServer().group(GROUP).option("radius", "how far to look in loaded chunks, default " + DEFAULT_RADIUS
                + ", at most " + MAX_RADIUS, ArgType.INT)
            .help("the bombs and hunting seekers around the player, nearest first")
            .field("count", "bombs found").field("armed", "of those, how many are counting down or hunting")
            .example("atomicbombs:bombs radius=128"));
        BlockpilotApi.register(AtomicBombs.MOD_ID, CommandSpec.query("status", BlockpilotCommands::status)
            .onServer().group(GROUP)
            .help("what blasts are still doing in the player's dimension and what they did to the player; "
                + "wait atomicbombs:status until active==0 returns once a blast has played out")
            .field("craters", "craters being dug").field("fires", "fire rings spreading")
            .field("clouds", "mushroom clouds in the air").field("debris", "debris throws")
            .field("aftereffects", "blasts still raining ash and smoke")
            .field("queued", "chained blasts and Sundial stages still to come")
            .field("active", "the sum of all the above")
            .field("fallout", "fallout zones ticking; lasts minutes, so not part of active")
            .field("ruins", "Sundial ruin zones; never end, so not part of active")
            .field("lingering", "finished craters waiting for ground that was not loaded; wait on players, so not part of active")
            .field("dose", "the player's radiation dose").field("stage", "radiation sickness stage, 0 for none")
            .field("winter", "how far the nuclear winter has darkened the sky, 0 to 1")
            .field("days", "days the winter has lasted, -1 without one")
            .example("atomicbombs:status"));
    }

    private static Action detonate(CommandContext context, Args args) throws CommandException {
        ServerLevel level = level(player());
        Vec3 center = center(context, args, level);
        NukeSettings settings = NukeSettings.DEFAULT
            .withYield(args.numberOption("yield", NukeSettings.DEFAULT.yield()))
            .withFalloutMinutes(args.intOption("fallout", NukeSettings.DEFAULT.falloutMinutes()))
            .withFires(switchOption(args, "fires", NukeSettings.DEFAULT.fires()))
            .withCrater(switchOption(args, "crater", NukeSettings.DEFAULT.crater()))
            .withStorm(switchOption(args, "storm", NukeSettings.DEFAULT.storm()));
        NukeDetonation.detonate(level, center, settings);
        return done(new Fields().put("at", text(center)).put("yield", settings.yield()));
    }

    private static Action sundial(CommandContext context, Args args) throws CommandException {
        ServerLevel level = level(player());
        Vec3 center = center(context, args, level);
        SundialDetonation.detonate(level, center);
        return done(new Fields().put("at", text(center)));
    }

    private static Action arm(CommandContext context, Args args) throws CommandException {
        ServerLevel level = level(player());
        BlockPos pos = blockPos(context, args, level);
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof Bomb bomb)) {
            throw new CommandException("no_bomb", pos.toShortString());
        }
        BlockPos anchor = bomb.anchor(pos, state);
        // Each bomb takes the settings it has (a countdown, what to hunt) the way its panel would, before arming.
        try {
            bomb.configure(level, anchor, name -> args.hasOption(name) ? args.option(name) : null);
        } catch (IllegalArgumentException exception) {
            throw new CommandException("bad_option", exception.getMessage());
        }
        if (!bomb.arm(level, anchor)) {
            throw new CommandException("not_armed", id(state.getBlock()) + " at " + pos.toShortString()
                + " is incomplete or has nothing set to hunt");
        }
        Fields fields = new Fields().put("bomb", id(state.getBlock()));
        return done(bomb.isArmed(level, anchor) ? fields.put("fuse", bomb.secondsLeft(level, anchor)) : fields);
    }

    private static Action disarm(CommandContext context, Args args) throws CommandException {
        ServerLevel level = level(player());
        BlockPos pos = blockPos(context, args, level);
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof Bomb bomb)) {
            throw new CommandException("no_bomb", pos.toShortString());
        }
        bomb.disarm(level, bomb.anchor(pos, state));
        return done(new Fields().put("bomb", id(state.getBlock())));
    }

    private static Result bombs(CommandContext context, Args args) throws CommandException {
        ServerPlayer player = player();
        ServerLevel level = level(player);
        int radius = Mth.clamp(args.intOption("radius", DEFAULT_RADIUS), 1, MAX_RADIUS);
        Vec3 from = player.position();
        List<Found> found = new ArrayList<>();
        BlockPos center = player.blockPosition();
        int chunkX0 = SectionPos.blockToSectionCoord(center.getX() - radius);
        int chunkX1 = SectionPos.blockToSectionCoord(center.getX() + radius);
        int chunkZ0 = SectionPos.blockToSectionCoord(center.getZ() - radius);
        int chunkZ1 = SectionPos.blockToSectionCoord(center.getZ() + radius);
        for (int chunkX = chunkX0; chunkX <= chunkX1; chunkX++) {
            for (int chunkZ = chunkZ0; chunkZ <= chunkZ1; chunkZ++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk != null) {
                    ChunkBlocks.forEach(chunk, state -> state.getBlock() instanceof Bomb, (pos, state) -> {
                        double distance = Vec3.atCenterOf(pos).distanceTo(from);
                        // A multiblock is listed once, by its anchor.
                        if (distance <= radius && state.getBlock() instanceof Bomb bomb && bomb.anchor(pos, state).equals(pos)) {
                            found.add(block(level, pos, state, bomb, distance));
                        }
                    });
                }
            }
        }
        for (SeekerBomb seeker : level.getEntitiesOfClass(SeekerBomb.class, new AABB(center).inflate(radius))) {
            double distance = seeker.position().distanceTo(from);
            if (distance <= radius) {
                found.add(new Found(distance, true, Row.of("e" + seeker.getId(), new Fields()
                    .bare("bomb", BuiltInRegistries.ENTITY_TYPE.getKey(seeker.getType()).getPath())
                    .put("entity", "e" + seeker.getId())
                    .put("pos", text(seeker.position()))
                    .put("armed", true)
                    .put("target", seeker.getTarget().name())
                    .put("mode", seeker.getMode().getSerializedName()))));
            }
        }
        found.sort(Comparator.comparingDouble(Found::distance));
        return Result.ok(new Fields().put("count", found.size())
                .put("armed", found.stream().filter(Found::armed).count()))
            .withRows(found.stream().map(Found::row).toList());
    }

    private static Result status(CommandContext context, Args args) throws CommandException {
        ServerPlayer player = player();
        ServerLevel level = level(player);
        int craters = CraterDestruction.running(level);
        int fires = BlastFires.running(level);
        int clouds = MushroomCloud.running(level);
        int debris = BlastDebris.running(level);
        int aftereffects = BlastAftereffects.running(level);
        int queued = NukeDetonation.queued(level) + SundialDetonation.scheduled(level);
        MobEffectInstance radiation = player.getEffect(ModEffects.RADIATION.holder());
        long winterAge = NuclearWinter.ageTicks(level);
        return Result.ok(new Fields()
            .put("active", craters + fires + clouds + debris + aftereffects + queued)
            .put("craters", craters)
            .put("fires", fires)
            .put("clouds", clouds)
            .put("debris", debris)
            .put("aftereffects", aftereffects)
            .put("queued", queued)
            .put("fallout", FalloutGeiger.running(level))
            .put("ruins", WorldRuin.running(level))
            .put("lingering", CraterDestruction.lingering(level))
            .put("dose", round(FalloutGeiger.dose(player)))
            .put("stage", radiation != null ? radiation.getAmplifier() + 1 : 0)
            .put("winter", round(NuclearWinter.strength(level)))
            .put("days", winterAge < 0 ? -1 : winterAge / TICKS_PER_DAY));
    }

    /** One entry of {@code bombs}. */
    private record Found(double distance, boolean armed, Row row) {
    }

    private static Found block(ServerLevel level, BlockPos pos, BlockState state, Bomb bomb, double distance) {
        boolean armed = bomb.isArmed(level, pos);
        Fields fields = new Fields().bare("bomb", id(state.getBlock())).put("pos", pos.getX() + "," + pos.getY() + "," + pos.getZ())
            .put("armed", armed).put("fuse", armed ? bomb.secondsLeft(level, pos) : null);
        bomb.describe(level, pos, fields::put);
        return new Found(distance, armed, Row.of(pos.getX() + "," + pos.getY() + "," + pos.getZ(), fields));
    }

    /**
     * The player on the integrated server, whose level and position the commands act on. Found by the account the game
     * runs as, which never changes, rather than through the client's own player, which the server thread must not read.
     */
    private static ServerPlayer player() throws CommandException {
        Minecraft minecraft = Minecraft.getInstance();
        MinecraftServer server = minecraft.getSingleplayerServer();
        ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(minecraft.getUser().getProfileId());
        if (player == null) {
            throw new CommandException("not_in_world");
        }
        return player;
    }

    private static ServerLevel level(ServerPlayer player) {
        return (ServerLevel) player.level();
    }

    /** The position argument, which must be in the world and loaded: a blast must not be what loads its chunks. */
    private static Vec3 center(CommandContext context, Args args, ServerLevel level) throws CommandException {
        Position position = context.resolve(args.position("pos"));
        checkLoaded(level, BlockPos.containing(position.x(), position.y(), position.z()));
        return new Vec3(position.x(), position.y(), position.z());
    }

    private static BlockPos blockPos(CommandContext context, Args args, ServerLevel level) throws CommandException {
        Position position = context.resolve(args.position("pos"));
        BlockPos pos = new BlockPos(position.blockX(), position.blockY(), position.blockZ());
        checkLoaded(level, pos);
        return pos;
    }

    private static void checkLoaded(ServerLevel level, BlockPos pos) throws CommandException {
        if (!WorldBounds.containsLoaded(level, pos)) {
            throw new CommandException("unloaded", pos.toShortString());
        }
    }

    private static boolean switchOption(Args args, String name, boolean fallback) {
        return args.hasOption(name) ? args.option(name).equals("on") : fallback;
    }

    private static String id(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).getPath();
    }

    private static String text(Vec3 pos) {
        return String.format(Locale.ROOT, "%.1f,%.1f,%.1f", pos.x, pos.y, pos.z);
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    /** All of these act at once, so the action is over on its first tick. */
    private static Action done(Fields fields) {
        return () -> Result.ok(fields);
    }
}
