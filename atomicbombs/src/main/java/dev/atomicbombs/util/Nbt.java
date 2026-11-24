package dev.atomicbombs.util;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
//? if <1.21.5
import net.minecraft.nbt.Tag;

/**
 * Reads the mod's saved data the same way on every version: a missing value reads as zero, false or empty, as the
 * getters did before 1.21.5 made them return Optionals.
 */
public final class Nbt {
    private Nbt() {
    }

    /** The int under the key, or 0. */
    public static int getInt(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getIntOr(key, 0);
        *///?} else {
        return tag.getInt(key);
        //?}
    }

    /** The long under the key, or 0. */
    public static long getLong(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getLongOr(key, 0L);
        *///?} else {
        return tag.getLong(key);
        //?}
    }

    /** The double under the key, or 0. */
    public static double getDouble(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getDoubleOr(key, 0.0);
        *///?} else {
        return tag.getDouble(key);
        //?}
    }

    /** The boolean under the key, or false. */
    public static boolean getBoolean(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getBooleanOr(key, false);
        *///?} else {
        return tag.getBoolean(key);
        //?}
    }

    /** The compound under the key, or an empty one. */
    public static CompoundTag getCompound(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getCompoundOrEmpty(key);
        *///?} else {
        return tag.getCompound(key);
        //?}
    }

    /** The long array under the key, or an empty one. */
    public static long[] getLongArray(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getLongArray(key).orElse(new long[0]);
        *///?} else {
        return tag.getLongArray(key);
        //?}
    }

    /** The compounds in the list under the key; anything in it that is not a compound is skipped. */
    public static List<CompoundTag> getCompounds(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*ListTag list = tag.getListOrEmpty(key);
        *///?} else {
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        //?}
        List<CompoundTag> compounds = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i) instanceof CompoundTag compound) {
                compounds.add(compound);
            }
        }
        return compounds;
    }
}
