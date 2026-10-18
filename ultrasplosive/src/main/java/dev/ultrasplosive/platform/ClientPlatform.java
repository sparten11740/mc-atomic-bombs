package dev.ultrasplosive.platform;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
//? if >=1.21.5 {
/*import javax.annotation.Nullable;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
*///?} else {
import net.minecraft.client.resources.model.BakedModel;
//?}

/** The client-only counterpart of {@link Platform}, installed by the loader's client entry point. */
public final class ClientPlatform {
    public interface Services {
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

    private static Services services;

    private ClientPlatform() {
    }

    public static void install(Services implementation) {
        services = implementation;
    }

    public static void sendToServer(CustomPacketPayload payload) {
        services.sendToServer(payload);
    }

    //? if >=1.21.5 {
    /*@Nullable
    public static BlockStateModel standaloneModel(ResourceLocation id) {
    *///?} else {
    public static BakedModel standaloneModel(ResourceLocation id) {
    //?}
        return services.standaloneModel(id);
    }
}
