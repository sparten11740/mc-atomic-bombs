package dev.atomicbombs.platform;

import dev.atomicbombs.AtomicBombs;
import java.nio.file.Path;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What the mod needs from the mod loader it runs on. The loader's entry point (platform.neoforge or
 * platform.fabric, only one of which is in any jar) installs the implementation before anything else runs, so the
 * rest of the mod calls these without knowing which loader it is on.
 */
public final class Platform {
    /** The loader-specific half; see NeoForgePlatform and FabricPlatform. */
    public interface Services {
        /** See {@link Platform#isModLoaded}. */
        boolean isModLoaded(String modId);

        /** See {@link Platform#configDir}. */
        Path configDir();

        /** See {@link Platform#registerKeyed}; under the given namespace. */
        <R, T extends R> Registered<R, T> register(String namespace,
            ResourceKey<? extends Registry<R>> registry, String name, Function<ResourceKey<R>, T> factory);

        /** See {@link Platform#addToCreativeTab}. */
        void addToCreativeTab(ResourceKey<CreativeModeTab> tab, Supplier<? extends ItemLike> item);

        /** See {@link Platform#sendToPlayer}. */
        void sendToPlayer(ServerPlayer player, CustomPacketPayload payload);

        /** See {@link Platform#isFlammable}. */
        boolean isFlammable(BlockState state, ServerLevel level, BlockPos pos, Direction face);

        /** See {@link Platform#blockEntityType}. */
        <T extends BlockEntity> BlockEntityType<T> blockEntityType(BiFunction<BlockPos, BlockState, T> factory, Block block);
    }

    /** The loader's half, once installed. */
    private static Services services;

    private Platform() {
    }

    /** Installs the loader's half; the loader's entry point calls this before anything else. */
    public static void install(Services implementation) {
        services = implementation;
    }

    /** The loader's half; failing loudly if the entry point has not installed it yet. */
    private static Services services() {
        if (services == null) {
            throw new IllegalStateException("No platform installed; the loader's entry point has to install one first");
        }
        return services;
    }

    /** Whether another mod with that id is present, for optional compatibility code. */
    public static boolean isModLoaded(String modId) {
        return services().isModLoaded(modId);
    }

    /** The folder the game keeps mod config files in. */
    public static Path configDir() {
        return services().configDir();
    }

    /**
     * Registers a game object under the mod's namespace. The factory may run later (NeoForge registers everything
     * in one go once the game asks for it), so the result is only readable once registration is over.
     */
    public static <R, T extends R> Registered<R, T> register(
        ResourceKey<? extends Registry<R>> registry, String name, Supplier<T> factory) {
        return register(AtomicBombs.MOD_ID, registry, name, factory);
    }

    /** As {@link #register}, under an add-on's own namespace, so add-ons share this mod's registration. */
    public static <R, T extends R> Registered<R, T> register(
        String namespace, ResourceKey<? extends Registry<R>> registry, String name, Supplier<T> factory) {
        return services().register(namespace, registry, name, key -> factory.get());
    }

    /** As {@link #register}, for objects that need their own registry key to be built (blocks, items, entities). */
    public static <R, T extends R> Registered<R, T> registerKeyed(
        ResourceKey<? extends Registry<R>> registry, String name, Function<ResourceKey<R>, T> factory) {
        return services().register(AtomicBombs.MOD_ID, registry, name, factory);
    }

    /** Lists an item at the end of a vanilla creative tab. */
    public static void addToCreativeTab(ResourceKey<CreativeModeTab> tab, Supplier<? extends ItemLike> item) {
        services().addToCreativeTab(tab, item);
    }

    /** Sends a packet to one player's client. */
    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        services().sendToPlayer(player, payload);
    }

    /** Whether fire can burn the block from that side. NeoForge lets blocks answer per side; Fabric does not. */
    public static boolean isFlammable(BlockState state, ServerLevel level, BlockPos pos, Direction face) {
        return services().isFlammable(state, level, pos, face);
    }

    /**
     * A block entity type for one block. From 1.21.2 the game makes one with a constructor it keeps private until
     * 26.2: NeoForge opens it up, and on Fabric, Fabric API builds the type instead.
     */
    public static <T extends BlockEntity> BlockEntityType<T> blockEntityType(BiFunction<BlockPos, BlockState, T> factory, Block block) {
        return services().blockEntityType(factory, block);
    }
}
