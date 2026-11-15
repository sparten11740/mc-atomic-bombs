package dev.atomicbombs.network;

import dev.atomicbombs.platform.Payloads;

/** Registers every payload with the loader's networking. */
public final class ModNetwork {
    /**
     * Bump whenever a payload's wire format changes, so mismatched client and server refuse to connect. Only NeoForge
     * checks it; Fabric API's networking has no protocol version.
     */
    public static final String PROTOCOL = "6";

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

        default void nuclearWinter(NuclearWinterPayload payload) {
        }

        default void skyPlume(SkyPlumePayload payload) {
        }

        default void shockFront(ShockFrontPayload payload) {
        }
    }

    private static ClientHandler client = new ClientHandler() {
    };

    private ModNetwork() {
    }

    public static void setClientHandler(ClientHandler handler) {
        client = handler;
    }

    public static void register(Payloads payloads) {
        payloads.toClient(BlastEffectsPayload.TYPE, BlastEffectsPayload.STREAM_CODEC, payload -> client.blastEffects(payload));
        payloads.toClient(BlastFogPayload.TYPE, BlastFogPayload.STREAM_CODEC, payload -> client.blastFog(payload));
        payloads.toClient(BlastGloomPayload.TYPE, BlastGloomPayload.STREAM_CODEC, payload -> client.blastGloom(payload));
        payloads.toClient(NuclearWinterPayload.TYPE, NuclearWinterPayload.STREAM_CODEC, payload -> client.nuclearWinter(payload));
        payloads.toClient(SkyPlumePayload.TYPE, SkyPlumePayload.STREAM_CODEC, payload -> client.skyPlume(payload));
        payloads.toClient(ShockFrontPayload.TYPE, ShockFrontPayload.STREAM_CODEC, payload -> client.shockFront(payload));
        payloads.toServer(CreativeNukePayload.TYPE, CreativeNukePayload.STREAM_CODEC, CreativeNukePayload::handle);
        payloads.toServer(SeekerPanelPayload.TYPE, SeekerPanelPayload.STREAM_CODEC, SeekerPanelPayload::handle);
        payloads.toServer(SundialPanelPayload.TYPE, SundialPanelPayload.STREAM_CODEC, SundialPanelPayload::handle);
    }
}
