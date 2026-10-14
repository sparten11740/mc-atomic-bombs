package dev.ultrasplosive;

import dev.ultrasplosive.block.CreativeNukeBlock;
import dev.ultrasplosive.block.SeekerBlock;
import dev.ultrasplosive.client.BlastEffectsClient;
import dev.ultrasplosive.client.BlastFogClient;
import dev.ultrasplosive.client.BlastGloomClient;
import dev.ultrasplosive.client.ClientParticles;
import dev.ultrasplosive.client.CreativeNukeClient;
import dev.ultrasplosive.client.DevAutoJoin;
import dev.ultrasplosive.client.FlyingNukeRenderer;
import dev.ultrasplosive.client.SeekerBombRenderer;
import dev.ultrasplosive.network.BlastEffectsPayload;
import dev.ultrasplosive.network.BlastFogPayload;
import dev.ultrasplosive.network.BlastGloomPayload;
import dev.ultrasplosive.network.ModNetwork;
import dev.ultrasplosive.registry.ModEntities;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;

/** The client half of the mod: everything that renders, plays sounds or opens screens is wired up here. */
@Mod(value = Ultrasplosive.MOD_ID, dist = Dist.CLIENT)
public final class UltrasplosiveClient {

    public UltrasplosiveClient(IEventBus modEventBus) {
        CreativeNukeBlock.setPanelOpener(CreativeNukeClient::openPanel);
        SeekerBlock.setPanelOpener(CreativeNukeClient::openSeekerPanel);
        ModNetwork.setClientHandler(new ModNetwork.ClientHandler() {
            @Override
            public void blastEffects(BlastEffectsPayload payload) {
                BlastEffectsClient.receive(payload);
            }

            @Override
            public void blastFog(BlastFogPayload payload) {
                BlastFogClient.receive(payload);
            }

            @Override
            public void blastGloom(BlastGloomPayload payload) {
                BlastGloomClient.receive(payload);
            }
        });
        modEventBus.addListener(ClientParticles::onRegisterParticleProviders);
        modEventBus.addListener(UltrasplosiveClient::onRegisterRenderers);
        modEventBus.addListener(FlyingNukeRenderer::onRegisterModels);
        NeoForge.EVENT_BUS.addListener(BlastEffectsClient::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(BlastEffectsClient::onRenderGui);
        NeoForge.EVENT_BUS.addListener(BlastEffectsClient::onPlaySound);
        NeoForge.EVENT_BUS.addListener(BlastFogClient::onRenderFog);
        NeoForge.EVENT_BUS.addListener(BlastFogClient::onFogColor);
        NeoForge.EVENT_BUS.addListener(BlastGloomClient::onFogColor);
        NeoForge.EVENT_BUS.addListener(BlastGloomClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(DevAutoJoin::onScreenOpening);
    }

    private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.FLYING_NUKE.get(), FlyingNukeRenderer::new);
        event.registerEntityRenderer(ModEntities.SEEKER.get(), SeekerBombRenderer::new);
    }
}
