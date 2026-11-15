package dev.atomicbombs.platform;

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
        boolean isModLoaded(String modId);

        Path configDir();

        <R, T extends R> Registered<R, T> register(
            ResourceKey<? extends Registry<R>> registry, String name, Function<ResourceKey<R>, T> factory);

        void addToCreativeTab(ResourceKey<CreativeModeTab> tab, Supplier<? extends ItemLike> item);

        void sendToPlayer(ServerPlayer player, CustomPacketPayload payload);

        boolean isFlammable(BlockState state, ServerLevel level, BlockPos pos, Direction face);

        <T extends BlockEntity> BlockEntityType<T> blockEntityType(BiFunction<BlockPos, BlockState, T> factory, Block block);
    }

    private static Services services;

    private Platform() {
    }

    public static void install(Services implementation) {
        services = implementation;
    }

    private static Services services() {
        if (services == null) {
            throw new IllegalStateException("No platform installed; the loader's entry point has to install one first");
        }
        return services;
    }

    public static boolean isModLoaded(String modId) {
        return services().isModLoaded(modId);
    }

    public static Path configDir() {
        return services().configDir();
    }

    /**
     * Registers a game object under the mod's namespace. The factory may run later (NeoForge registers everything
     * in one go once the game asks for it), so the result is only readable once registration is over.
     */
    public static <R, T extends R> Registered<R, T> register(
        ResourceKey<? extends Registry<R>> registry, String name, Supplier<T> factory) {
        return services().register(registry, name, key -> factory.get());
    }

    /** As {@link #register}, for objects that need their own registry key to be built (blocks, items, entities). */
    public static <R, T extends R> Registered<R, T> registerKeyed(
        ResourceKey<? extends Registry<R>> registry, String name, Function<ResourceKey<R>, T> factory) {
        return services().register(registry, name, factory);
    }

    /** Lists an item at the end of a vanilla creative tab. */
    public static void addToCreativeTab(ResourceKey<CreativeModeTab> tab, Supplier<? extends ItemLike> item) {
        services().addToCreativeTab(tab, item);
    }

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
