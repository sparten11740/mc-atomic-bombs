package dev.ultrasplosive.platform.fabric;

import dev.ultrasplosive.Ultrasplosive;
import dev.ultrasplosive.platform.Platform;
import dev.ultrasplosive.platform.Registered;
import dev.ultrasplosive.platform.fabric.mixin.FireBlockInvoker;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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
import net.minecraft.world.level.block.Blocks;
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
        ResourceKey<R> key = ResourceKey.create(registry, ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, name));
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
        return ((FireBlockInvoker) Blocks.FIRE).ultrasplosive$getBurnOdds(state) > 0;
    }
}
