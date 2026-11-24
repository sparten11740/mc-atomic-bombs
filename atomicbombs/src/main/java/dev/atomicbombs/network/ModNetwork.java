package dev.atomicbombs.network;

import dev.atomicbombs.platform.Payloads;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Registers every payload with the loader's networking. */
public final class ModNetwork {
    /**
     * Bump whenever a payload's wire format changes, so mismatched client and server refuse to connect. Only NeoForge
     * checks it; Fabric API's networking has no protocol version.
     */
    public static final String PROTOCOL = "7";
    /**
     * What the client does with each kind of packet the server sends. The client entry point fills it in; a dedicated
     * server leaves it empty, so nothing here refers to a client class, and a packet nobody handles is ignored.
     */
    private static final Map<CustomPacketPayload.Type<?>, List<Consumer<?>>> CLIENT_HANDLERS = new HashMap<>();

    private ModNetwork() {
    }

    /** Has the client run a handler for every packet of a kind; several may take the same kind, in the order given. */
    public static <T extends CustomPacketPayload> void onClient(CustomPacketPayload.Type<T> type, Consumer<T> handler) {
        CLIENT_HANDLERS.computeIfAbsent(type, ignored -> new ArrayList<>()).add(handler);
    }

    /** Registers the payloads with the loader, called once at startup on both sides. */
    public static void register(Payloads payloads) {
        toClient(payloads, BlastEffectsPayload.TYPE, BlastEffectsPayload.STREAM_CODEC);
        toClient(payloads, BlastFogPayload.TYPE, BlastFogPayload.STREAM_CODEC);
        toClient(payloads, BlastGloomPayload.TYPE, BlastGloomPayload.STREAM_CODEC);
        toClient(payloads, NuclearWinterPayload.TYPE, NuclearWinterPayload.STREAM_CODEC);
        toClient(payloads, SkyPlumePayload.TYPE, SkyPlumePayload.STREAM_CODEC);
        toClient(payloads, ShockFrontPayload.TYPE, ShockFrontPayload.STREAM_CODEC);
        toClient(payloads, SirenPayload.TYPE, SirenPayload.STREAM_CODEC);
        payloads.toServer(CreativeNukePayload.TYPE, CreativeNukePayload.STREAM_CODEC, CreativeNukePayload::handle);
        payloads.toServer(SeekerPanelPayload.TYPE, SeekerPanelPayload.STREAM_CODEC, SeekerPanelPayload::handle);
        payloads.toServer(SundialPanelPayload.TYPE, SundialPanelPayload.STREAM_CODEC, SundialPanelPayload::handle);
    }

    /** Registers a packet for the client, handing each one received to whatever {@link #onClient} installed. */
    private static <T extends CustomPacketPayload> void toClient(
        Payloads payloads, CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec
    ) {
        payloads.toClient(type, codec, payload -> dispatch(type, payload));
    }

    /** Runs every handler installed for a packet's kind, in the order given. */
    @SuppressWarnings("unchecked")
    private static <T extends CustomPacketPayload> void dispatch(CustomPacketPayload.Type<T> type, T payload) {
        for (Consumer<?> handler : CLIENT_HANDLERS.getOrDefault(type, List.of())) {
            ((Consumer<T>) handler).accept(payload);
        }
    }
}
