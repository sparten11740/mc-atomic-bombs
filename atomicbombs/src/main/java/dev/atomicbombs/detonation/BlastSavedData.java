package dev.atomicbombs.detonation;

import dev.atomicbombs.detonation.terrain.CraterDestruction;
import dev.atomicbombs.detonation.terrain.WorldRuin;
import dev.atomicbombs.radiation.FalloutGeiger;
import dev.atomicbombs.util.Nbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
//? if >=26.1 {
/*import dev.atomicbombs.AtomicBombs;
import net.minecraft.resources.ResourceLocation;
*///?}
//? if >=1.21.5 {
/*import net.minecraft.world.level.saveddata.SavedDataType;
*///?} else {
import net.minecraft.core.HolderLookup;
//?}

/**
 * Keeps a level's unfinished blast work across a save and restart: craters still being dug, fallout still
 * ticking, chained bombs and storms still due, how far Sundial's ruin has spread, its nuclear winter, its quake still
 * running out and the chunks forced for armed bombs. Without it a server stopped mid-crater came back with half a bowl
 * and the fallout gone. The purely visual parts of a blast (cloud, debris, wave, fires' smoke) are not kept; they are
 * over within a minute or two and would make no sense replayed.
 */
public final class BlastSavedData extends SavedData {
    // What the work is saved as: a file in the level's data folder, named by an id from 26.1 on.
    //? if >=26.1 {
    /*private static final ResourceLocation NAME = AtomicBombs.id("blasts");
    *///?} else {
    private static final String NAME = "atomicbombs_blasts";
    //?}
    private final ServerLevel level;

    private BlastSavedData(ServerLevel level) {
        this.level = level;
    }

    /** Loads the level's saved blast work (if any) back into the running task lists as the level comes up. */
    public static void onLevelLoad(ServerLevel level) {
        //? if >=1.21.5 {
        /*// The data belongs to this level, so it gets a type of its own whose codec loads into the level.
        level.getDataStorage().computeIfAbsent(new SavedDataType<>(
            NAME,
            () -> new BlastSavedData(level),
            CompoundTag.CODEC.xmap(tag -> new BlastSavedData(level).restore(tag), data -> data.write(new CompoundTag())),
            null
        ));
        *///?} else {
        level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(
            () -> new BlastSavedData(level),
            (tag, registries) -> new BlastSavedData(level).restore(tag),
            null
        ), NAME);
        //?}
    }

    private BlastSavedData restore(CompoundTag tag) {
        CraterDestruction.load(level, Nbt.getCompounds(tag, "craters"));
        FalloutGeiger.load(level, Nbt.getCompounds(tag, "fallout"));
        NukeDetonation.load(level, Nbt.getCompound(tag, "detonation"));
        WorldRuin.load(level, Nbt.getCompounds(tag, "ruins"));
        NuclearWinter.load(level, Nbt.getCompound(tag, "winter"));
        SundialPanic.load(level, Nbt.getCompounds(tag, "quakes"));
        SundialDetonation.load(level, Nbt.getCompounds(tag, "sundials"));
        BlastChunks.load(level, Nbt.getCompounds(tag, "fuseChunks"));
        return this;
    }

    private CompoundTag write(CompoundTag tag) {
        tag.put("craters", CraterDestruction.save(level));
        tag.put("fallout", FalloutGeiger.save(level));
        tag.put("detonation", NukeDetonation.save(level));
        tag.put("ruins", WorldRuin.save(level));
        tag.put("winter", NuclearWinter.save(level));
        tag.put("quakes", SundialPanic.save(level));
        tag.put("sundials", SundialDetonation.save(level));
        tag.put("fuseChunks", BlastChunks.save(level));
        return tag;
    }

    //? if <1.21.5 {
    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return write(tag);
    }
    //?}

    /** The work changes every tick while it runs, so the snapshot is always taken fresh when the level saves. */
    @Override
    public boolean isDirty() {
        return true;
    }
}
