package dev.atomicbombs.platform.fabric;

import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.platform.Registered;
import dev.atomicbombs.platform.fabric.mixin.FireBlockInvoker;
import java.nio.file.Path;
//? if >=26.2
/*import java.util.Set;*/
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
//? if >=1.21.2 && <26.2
/*import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;*/
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** The platform on Fabric: registers straight into the game's registries, with Fabric API for the rest. */
final class FabricPlatform implements Platform.Services {
    @Override
    public boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    @Override
    public Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    @SuppressWarnings("unchecked")
    public <R, T extends R> Registered<R, T> register(
        ResourceKey<? extends Registry<R>> registry, String name, Function<ResourceKey<R>, T> factory) {
        //? if >=1.21.11 {
        /*Registry<R> target = (Registry<R>) BuiltInRegistries.REGISTRY.getValue(registry.identifier());
        *///?} else {
        Registry<R> target = (Registry<R>) BuiltInRegistries.REGISTRY.get(registry.location());
        //?}
        ResourceKey<R> key = ResourceKey.create(registry, ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, name));
        T value = factory.apply(key);
        Holder<R> holder = Registry.registerForHolder(target, key, value);
        return new Registered<>() {
            @Override
            public T get() {
                return value;
            }

            @Override
            public Holder<R> holder() {
                return holder;
            }
        };
    }

    @Override
    public void addToCreativeTab(ResourceKey<CreativeModeTab> tab, Supplier<? extends ItemLike> item) {
        ItemGroupEvents.modifyEntriesEvent(tab).register(entries -> entries.accept(item.get()));
    }

    @Override
    public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        ServerPlayNetworking.send(player, payload);
    }

    @Override
    public boolean isFlammable(BlockState state, ServerLevel level, BlockPos pos, Direction face) {
        return ((FireBlockInvoker) Blocks.FIRE).atomicbombs$getBurnOdds(state) > 0;
    }

    /** Below 26.2 the game keeps the type's constructor private, and Fabric API widens it only for itself. */
    @Override
    public <T extends BlockEntity> BlockEntityType<T> blockEntityType(BiFunction<BlockPos, BlockState, T> factory, Block block) {
        //? if >=26.2 {
        /*return new BlockEntityType<>(factory::apply, Set.of(block));
        *///?} else if >=1.21.2 {
        /*return FabricBlockEntityTypeBuilder.create(factory::apply, block).build();
        *///?} else {
        return BlockEntityType.Builder.of(factory::apply, block).build(null);
        //?}
    }
}
