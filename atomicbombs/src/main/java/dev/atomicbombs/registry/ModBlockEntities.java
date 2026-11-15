package dev.atomicbombs.registry;

import dev.atomicbombs.block.CreativeNukeBlockEntity;
import dev.atomicbombs.block.SundialBlockEntity;
import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.platform.Registered;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
    public static final Registered<BlockEntityType<?>, BlockEntityType<CreativeNukeBlockEntity>> CREATIVE_NUKE =
        Platform.register(Registries.BLOCK_ENTITY_TYPE, "creative_nuke",
            () -> Platform.blockEntityType(CreativeNukeBlockEntity::new, ModBlocks.CREATIVE_NUKE.get()));
    public static final Registered<BlockEntityType<?>, BlockEntityType<SundialBlockEntity>> SUNDIAL =
        Platform.register(Registries.BLOCK_ENTITY_TYPE, "sundial",
            () -> Platform.blockEntityType(SundialBlockEntity::new, ModBlocks.SUNDIAL.get()));

    private ModBlockEntities() {
    }

    /** Loading the class registers everything above; the entry point calls this to make sure it is loaded. */
    public static void register() {
    }
}
