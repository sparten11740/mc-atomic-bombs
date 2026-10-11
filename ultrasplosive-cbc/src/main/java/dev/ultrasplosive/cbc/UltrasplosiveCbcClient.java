package dev.ultrasplosive.cbc;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonProjectileRenderer;

/** The flying shell renders like CBC's own: the shell block turned along its flight, with the tracer glow. */
@Mod(value = UltrasplosiveCbc.MOD_ID, dist = Dist.CLIENT)
public final class UltrasplosiveCbcClient {
    public UltrasplosiveCbcClient(IEventBus modEventBus) {
        modEventBus.addListener(UltrasplosiveCbcClient::onRegisterRenderers);
    }

    private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(CbcRegistry.NUCLEAR_SHELL_PROJECTILE.get(), BigCannonProjectileRenderer::new);
    }
}
