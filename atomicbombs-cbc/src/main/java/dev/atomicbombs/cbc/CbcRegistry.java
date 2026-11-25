package dev.atomicbombs.cbc;

import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.platform.Registered;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import rbasamoyai.createbigcannons.munitions.FuzedProjectileBlockItem;

/** The add-on's game objects, registered through the core mod's platform under the add-on's namespace. */
public final class CbcRegistry {
    // The same block properties CBC gives its own shells.
    public static final Registered<Block, NuclearShellBlock> NUCLEAR_SHELL = Platform.register(
        AtomicBombsCbc.MOD_ID, Registries.BLOCK, "nuclear_shell",
        () -> new NuclearShellBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(2.0F, 3.0F).sound(SoundType.STONE).noOcclusion())
    );
    public static final Registered<Item, FuzedProjectileBlockItem> NUCLEAR_SHELL_ITEM = Platform.register(
        AtomicBombsCbc.MOD_ID, Registries.ITEM, "nuclear_shell",
        () -> new FuzedProjectileBlockItem(NUCLEAR_SHELL.get(), new Item.Properties())
    );
    // CBC's settings for big cannon shells: tracked from far, updated every tick, and moved by Ritchie's Projectile
    // Lib's precise motion sync rather than vanilla velocity packets.
    public static final Registered<EntityType<?>, EntityType<NuclearShellProjectile>> NUCLEAR_SHELL_PROJECTILE = Platform.register(
        AtomicBombsCbc.MOD_ID, Registries.ENTITY_TYPE, "nuclear_shell",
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

    /** Loading the class registers everything above; the add-on's constructor calls this to make sure it is loaded. */
    static void register() {
    }
}
