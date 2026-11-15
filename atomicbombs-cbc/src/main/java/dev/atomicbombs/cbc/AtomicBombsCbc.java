package dev.atomicbombs.cbc;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.BlockEntityTypeAddBlocksEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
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
        modEventBus.addListener(AtomicBombsCbc::onBuildCreativeTab);
    }

    private static void onAddBlockEntityBlocks(BlockEntityTypeAddBlocksEvent event) {
        event.modify(FUZED_BLOCK, CbcRegistry.NUCLEAR_SHELL.get());
    }

    /** Ties the shell to CBC's common shell properties, read from munition_properties/projectiles/nuclear_shell.json. */
    private static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> MunitionPropertiesHandler.registerProjectileHandler(
            CbcRegistry.NUCLEAR_SHELL_PROJECTILE.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE));
    }

    private static void onBuildCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(CbcRegistry.NUCLEAR_SHELL_ITEM.get());
        }
    }
}
