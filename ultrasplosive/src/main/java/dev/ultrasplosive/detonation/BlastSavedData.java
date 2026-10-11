package dev.ultrasplosive.detonation;

import dev.ultrasplosive.detonation.terrain.CraterDestruction;
import dev.ultrasplosive.radiation.FalloutGeiger;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Keeps a level's unfinished blast work across a save and restart: craters still being dug, fallout still
 * ticking, chained bombs and storms still due. Without it a server stopped mid-crater came back with half a bowl
 * and the fallout gone. The purely visual parts of a blast (cloud, debris, wave, fires' smoke) are not kept; they
 * are over within a minute or two and would make no sense replayed.
 */
public final class BlastSavedData extends SavedData {
    private static final String NAME = "ultrasplosive_blasts";
    private final ServerLevel level;

    private BlastSavedData(ServerLevel level) {
        this.level = level;
    }

    /** Loads the level's saved blast work (if any) back into the running task lists as the level comes up. */
    public static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) {
            level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(
                () -> new BlastSavedData(level),
                (tag, registries) -> new BlastSavedData(level).restore(tag),
                null
            ), NAME);
        }
    }

    private BlastSavedData restore(CompoundTag tag) {
        CraterDestruction.load(level, tag.getList("craters", Tag.TAG_COMPOUND));
        FalloutGeiger.load(level, tag.getList("fallout", Tag.TAG_COMPOUND));
        NukeDetonation.load(level, tag.getCompound("detonation"));
        return this;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("craters", CraterDestruction.save(level));
        tag.put("fallout", FalloutGeiger.save(level));
        tag.put("detonation", NukeDetonation.save(level));
        return tag;
    }

    /** The work changes every tick while it runs, so the snapshot is always taken fresh when the level saves. */
    @Override
    public boolean isDirty() {
        return true;
    }
}
