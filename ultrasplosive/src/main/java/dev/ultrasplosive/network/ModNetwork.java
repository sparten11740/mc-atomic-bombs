package dev.ultrasplosive.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Registers every payload under one protocol version. */
public final class ModNetwork {
    /** Bump whenever a payload's wire format changes, so mismatched client and server refuse to connect. */
    private static final String PROTOCOL = "2";

    /**
     * What the client does with the blast packets the server sends. The client entry point installs the real one;
     * a dedicated server keeps this no-op, so nothing here ever refers to a client class.
     */
    public interface ClientHandler {
        default void blastEffects(BlastEffectsPayload payload) {
        }

        default void blastFog(BlastFogPayload payload) {
        }

        default void blastGloom(BlastGloomPayload payload) {
        }
    }

    private static ClientHandler client = new ClientHandler() {
    };

    private ModNetwork() {
    }

    public static void setClientHandler(ClientHandler handler) {
        client = handler;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL);
        registrar.playToClient(BlastEffectsPayload.TYPE, BlastEffectsPayload.STREAM_CODEC, (payload, context) -> client.blastEffects(payload));
        registrar.playToClient(BlastFogPayload.TYPE, BlastFogPayload.STREAM_CODEC, (payload, context) -> client.blastFog(payload));
        registrar.playToClient(BlastGloomPayload.TYPE, BlastGloomPayload.STREAM_CODEC, (payload, context) -> client.blastGloom(payload));
        registrar.playToServer(CreativeNukePayload.TYPE, CreativeNukePayload.STREAM_CODEC, CreativeNukePayload::handle);
        registrar.playToServer(SeekerPanelPayload.TYPE, SeekerPanelPayload.STREAM_CODEC, SeekerPanelPayload::handle);
    }
}
