package dev.atomicbombs.platform;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
//? if >=1.21.5 {
/*import javax.annotation.Nullable;
import net.minecraft.client.renderer.block.model.BlockStateModel;
*///?} else {
import net.minecraft.client.resources.model.BakedModel;
//?}

/** The client-only counterpart of {@link Platform}, installed by the loader's client entry point. */
public final class ClientPlatform {
    /** The loader-specific half; see NeoForgeClientEntrypoint and FabricClientEntrypoint. */
    public interface Services {
        /** See {@link ClientPlatform#sendToServer}. */
        void sendToServer(CustomPacketPayload payload);

        /**
         * A model baked on its own, outside any block state; the loader's client entry point asks for it to be baked.
         * On 1.21.5 and newer, null if it failed to load.
         */
        //? if >=1.21.5 {
        /*@Nullable BlockStateModel standaloneModel(ResourceLocation id);
        *///?} else {
        BakedModel standaloneModel(ResourceLocation id);
        //?}
    }

    /** The loader's client half, once installed. */
    private static Services services;

    private ClientPlatform() {
    }

    /** Installs the loader's client side; the loader's client entry point calls this before anything else. */
    public static void install(Services implementation) {
        services = implementation;
    }

    /** The loader's client half; failing loudly if the client entry point has not installed it yet. */
    private static Services services() {
        if (services == null) {
            throw new IllegalStateException("No client platform installed; the loader's client entry point has to install one first");
        }
        return services;
    }

    /** Sends a packet to the server the client is connected to. */
    public static void sendToServer(CustomPacketPayload payload) {
        services().sendToServer(payload);
    }

    /** A model baked on its own, outside any block state; see {@link Services#standaloneModel}. */
    //? if >=1.21.5 {
    /*@Nullable
    public static BlockStateModel standaloneModel(ResourceLocation id) {
    *///?} else {
    public static BakedModel standaloneModel(ResourceLocation id) {
    //?}
        return services().standaloneModel(id);
    }
}
