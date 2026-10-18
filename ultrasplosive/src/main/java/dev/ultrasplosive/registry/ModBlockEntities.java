package dev.ultrasplosive.registry;

import dev.ultrasplosive.block.CreativeNukeBlockEntity;
import dev.ultrasplosive.platform.Platform;
import dev.ultrasplosive.platform.Registered;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
    public static final Registered<BlockEntityType<?>, BlockEntityType<CreativeNukeBlockEntity>> CREATIVE_NUKE =
        Platform.register(Registries.BLOCK_ENTITY_TYPE, "creative_nuke",
            () -> BlockEntityType.Builder.of(CreativeNukeBlockEntity::new, ModBlocks.CREATIVE_NUKE.get()).build(null));

    private ModBlockEntities() {
    }

    /** Loading the class registers everything above; the entry point calls this to make sure it is loaded. */
    public static void register() {
    }
}
