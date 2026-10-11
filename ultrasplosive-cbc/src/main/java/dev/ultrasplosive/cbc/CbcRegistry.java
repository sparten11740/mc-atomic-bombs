package dev.ultrasplosive.cbc;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import rbasamoyai.createbigcannons.munitions.FuzedProjectileBlockItem;

public final class CbcRegistry {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(UltrasplosiveCbc.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(UltrasplosiveCbc.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, UltrasplosiveCbc.MOD_ID);

    // The same block properties CBC gives its own shells.
    public static final DeferredBlock<NuclearShellBlock> NUCLEAR_SHELL = BLOCKS.registerBlock(
        "nuclear_shell",
        NuclearShellBlock::new,
        BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(2.0F, 3.0F).sound(SoundType.STONE).noOcclusion()
    );
    public static final DeferredItem<FuzedProjectileBlockItem> NUCLEAR_SHELL_ITEM = ITEMS.register(
        "nuclear_shell", () -> new FuzedProjectileBlockItem(NUCLEAR_SHELL.get(), new Item.Properties())
    );
    // CBC's settings for big cannon shells: tracked from far, updated every tick, and moved by Ritchie's Projectile
    // Lib's precise motion sync rather than vanilla velocity packets.
    public static final DeferredHolder<EntityType<?>, EntityType<NuclearShellProjectile>> NUCLEAR_SHELL_PROJECTILE = ENTITY_TYPES.register(
        "nuclear_shell",
        () -> EntityType.Builder.<NuclearShellProjectile>of(NuclearShellProjectile::new, MobCategory.MISC)
            .sized(0.8F, 0.8F)
            .fireImmune()
            .clientTrackingRange(16)
            .updateInterval(1)
            .setShouldReceiveVelocityUpdates(false)
            .build("nuclear_shell")
    );

    private CbcRegistry() {
    }

    static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        ENTITY_TYPES.register(modEventBus);
    }
}
