package dev.ultrasplosive.registry;

import dev.ultrasplosive.Ultrasplosive;
import dev.ultrasplosive.block.CreativeNukeBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Ultrasplosive.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CreativeNukeBlockEntity>> CREATIVE_NUKE =
        BLOCK_ENTITIES.register("creative_nuke",
            () -> BlockEntityType.Builder.of(CreativeNukeBlockEntity::new, ModBlocks.CREATIVE_NUKE.get()).build(null));

    private ModBlockEntities() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCK_ENTITIES.register(modEventBus);
    }
}
