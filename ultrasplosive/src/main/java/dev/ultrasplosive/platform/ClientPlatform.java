package dev.ultrasplosive.platform;

import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** The client-only counterpart of {@link Platform}, installed by the loader's client entry point. */
public final class ClientPlatform {
    public interface Services {
        void sendToServer(CustomPacketPayload payload);

        /** A model baked on its own, outside any block state; the loader's client entry point asks for it to be baked. */
        BakedModel standaloneModel(ResourceLocation id);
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

    public static BakedModel standaloneModel(ResourceLocation id) {
        return services.standaloneModel(id);
    }
}
