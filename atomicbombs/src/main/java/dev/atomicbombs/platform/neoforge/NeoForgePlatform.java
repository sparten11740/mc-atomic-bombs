package dev.atomicbombs.platform.neoforge;

import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.platform.Registered;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
//? if >=1.21.2
/*import java.util.Set;*/
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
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
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The platform on NeoForge: deferred registers on the mod's event bus, NeoForge's networking and mod list. */
final class NeoForgePlatform implements Platform.Services {
    private final IEventBus modEventBus;
    private final Map<RegisterKey, DeferredRegister<?>> registers = new HashMap<>();
    private final List<TabEntry> tabEntries = new ArrayList<>();

    private record TabEntry(ResourceKey<CreativeModeTab> tab, Supplier<? extends ItemLike> item) {
    }

    /** Which deferred register an object goes to: one per namespace and registry. */
    private record RegisterKey(String namespace, ResourceKey<?> registry) {
    }

    NeoForgePlatform(IEventBus modEventBus) {
        this.modEventBus = modEventBus;
        modEventBus.addListener(this::buildCreativeTabs);
    }

    @Override
    public boolean isModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public <R, T extends R> Registered<R, T> register(String namespace,
        ResourceKey<? extends Registry<R>> registry, String name, Function<ResourceKey<R>, T> factory) {
        DeferredHolder<R, T> holder = registerFor(namespace, registry)
            .register(name, id -> factory.apply(ResourceKey.create(registry, id)));
        return new Registered<>() {
            @Override
            public T get() {
                return holder.get();
            }

            @Override
            public Holder<R> holder() {
                return holder;
            }
        };
    }

    /** One deferred register per namespace and registry, hooked to this mod's bus when first needed. */
    @SuppressWarnings("unchecked")
    private <R> DeferredRegister<R> registerFor(String namespace, ResourceKey<? extends Registry<R>> registry) {
        return (DeferredRegister<R>) registers.computeIfAbsent(new RegisterKey(namespace, registry), ignored -> {
            DeferredRegister<R> created = DeferredRegister.create(registry, namespace);
            created.register(modEventBus);
            return created;
        });
    }

    @Override
    public void addToCreativeTab(ResourceKey<CreativeModeTab> tab, Supplier<? extends ItemLike> item) {
        tabEntries.add(new TabEntry(tab, item));
    }

    private void buildCreativeTabs(BuildCreativeModeTabContentsEvent event) {
        for (TabEntry entry : tabEntries) {
            if (event.getTabKey() == entry.tab()) {
                event.accept(entry.item().get());
            }
        }
    }

    @Override
    public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    @Override
    public boolean isFlammable(BlockState state, ServerLevel level, BlockPos pos, Direction face) {
        return state.isFlammable(level, pos, face);
    }

    @Override
    public <T extends BlockEntity> BlockEntityType<T> blockEntityType(BiFunction<BlockPos, BlockState, T> factory, Block block) {
        //? if >=1.21.2 {
        /*return new BlockEntityType<>(factory::apply, Set.of(block));
        *///?} else {
        return BlockEntityType.Builder.of(factory::apply, block).build(null);
        //?}
    }
}
