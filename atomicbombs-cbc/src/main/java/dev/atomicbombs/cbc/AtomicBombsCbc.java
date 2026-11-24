package dev.atomicbombs.cbc;

import dev.atomicbombs.platform.Platform;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.BlockEntityTypeAddBlocksEvent;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.config.MunitionPropertiesHandler;

/**
 * Create Big Cannons support for AtomicBombs: a nuclear shell, loaded and fired like an HE shell, that sets off
 * the full Fat Man detonation where it lands.
 */
@Mod(AtomicBombsCbc.MOD_ID)
public final class AtomicBombsCbc {
    public static final String MOD_ID = "atomicbombs_cbc";
    /** CBC's block entity for shells that take a fuze; every shell block has to be registered with it. */
    private static final ResourceKey<BlockEntityType<?>> FUZED_BLOCK =
        ResourceKey.create(Registries.BLOCK_ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("createbigcannons", "fuzed_block"));

    public AtomicBombsCbc(IEventBus modEventBus) {
        CbcRegistry.register(modEventBus);
        modEventBus.addListener(AtomicBombsCbc::onAddBlockEntityBlocks);
        modEventBus.addListener(AtomicBombsCbc::onCommonSetup);
        // The core mod's platform puts it in the tab with the core's own items.
        Platform.addToCreativeTab(CreativeModeTabs.COMBAT, CbcRegistry.NUCLEAR_SHELL_ITEM);
    }

    private static void onAddBlockEntityBlocks(BlockEntityTypeAddBlocksEvent event) {
        event.modify(FUZED_BLOCK, CbcRegistry.NUCLEAR_SHELL.get());
    }

    /** Ties the shell to CBC's common shell properties, read from munition_properties/projectiles/nuclear_shell.json. */
    private static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> MunitionPropertiesHandler.registerProjectileHandler(
            CbcRegistry.NUCLEAR_SHELL_PROJECTILE.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE));
    }
}
