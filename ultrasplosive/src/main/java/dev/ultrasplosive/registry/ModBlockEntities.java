package dev.ultrasplosive.registry;

import dev.ultrasplosive.block.CreativeNukeBlockEntity;
import dev.ultrasplosive.platform.Platform;
import dev.ultrasplosive.platform.Registered;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
//? if >=1.21.2
/*import java.util.Set;*/

public final class ModBlockEntities {
    public static final Registered<BlockEntityType<?>, BlockEntityType<CreativeNukeBlockEntity>> CREATIVE_NUKE =
        Platform.register(Registries.BLOCK_ENTITY_TYPE, "creative_nuke",
            //? if >=1.21.2 {
            /*() -> new BlockEntityType<>(CreativeNukeBlockEntity::new, Set.of(ModBlocks.CREATIVE_NUKE.get())));
            *///?} else {
            () -> BlockEntityType.Builder.of(CreativeNukeBlockEntity::new, ModBlocks.CREATIVE_NUKE.get()).build(null));
            //?}

    private ModBlockEntities() {
    }

    /** Loading the class registers everything above; the entry point calls this to make sure it is loaded. */
    public static void register() {
    }
}
