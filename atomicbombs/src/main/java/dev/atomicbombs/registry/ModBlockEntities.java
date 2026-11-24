package dev.atomicbombs.registry;

import dev.atomicbombs.block.CreativeNukeBlockEntity;
import dev.atomicbombs.block.SundialBlockEntity;
import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.platform.Registered;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** The mod's block entity types: the creative Fat Man's panel settings and Sundial's countdown, each at the anchor. */
public final class ModBlockEntities {
    /** The creative Fat Man's panel settings and countdown. */
    public static final Registered<BlockEntityType<?>, BlockEntityType<CreativeNukeBlockEntity>> CREATIVE_NUKE =
        Platform.register(Registries.BLOCK_ENTITY_TYPE, "creative_nuke",
            () -> Platform.blockEntityType(CreativeNukeBlockEntity::new, ModBlocks.CREATIVE_NUKE.get()));
    /** Sundial's countdown. */
    public static final Registered<BlockEntityType<?>, BlockEntityType<SundialBlockEntity>> SUNDIAL =
        Platform.register(Registries.BLOCK_ENTITY_TYPE, "sundial",
            () -> Platform.blockEntityType(SundialBlockEntity::new, ModBlocks.SUNDIAL.get()));

    private ModBlockEntities() {
    }

    /** Loading the class registers everything above; the entry point calls this to make sure it is loaded. */
    public static void register() {
    }
}
