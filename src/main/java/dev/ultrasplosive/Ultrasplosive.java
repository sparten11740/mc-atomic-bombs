package dev.ultrasplosive;

import com.mojang.logging.LogUtils;
import dev.ultrasplosive.block.CreativeNukeBlock;
import dev.ultrasplosive.block.ModBlockEntities;
import dev.ultrasplosive.block.ModBlocks;
import dev.ultrasplosive.block.TntIgnition;
import dev.ultrasplosive.client.BlastEffectsClient;
import dev.ultrasplosive.client.BlastFogClient;
import dev.ultrasplosive.client.BlastGloomClient;
import dev.ultrasplosive.client.CreativeNukeClient;
import dev.ultrasplosive.client.DevAutoJoin;
import dev.ultrasplosive.client.GloomOverworldEffects;
import dev.ultrasplosive.effect.ModEffects;
import dev.ultrasplosive.explosion.BlastAftereffects;
import dev.ultrasplosive.explosion.BlastDebris;
import dev.ultrasplosive.explosion.BlastFires;
import dev.ultrasplosive.explosion.CraterDestruction;
import dev.ultrasplosive.explosion.FalloutGeiger;
import dev.ultrasplosive.explosion.MushroomCloud;
import dev.ultrasplosive.explosion.NukeDetonation;
import dev.ultrasplosive.explosion.Tsunami;
import dev.ultrasplosive.network.BlastEffectsPayload;
import dev.ultrasplosive.network.BlastFogPayload;
import dev.ultrasplosive.network.BlastGloomPayload;
import dev.ultrasplosive.network.CreativeNukePayload;
import dev.ultrasplosive.particle.ModParticles;
import dev.ultrasplosive.sound.ModSounds;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(Ultrasplosive.MOD_ID)
public final class Ultrasplosive {
    public static final String MOD_ID = "ultrasplosive";
    private static final Logger LOGGER = LogUtils.getLogger();

    public Ultrasplosive(IEventBus modEventBus) {
        ModBlocks.register(modEventBus);
        ModBlockEntities.register(modEventBus);
        ModSounds.register(modEventBus);
        ModParticles.register(modEventBus);
        ModEffects.register(modEventBus);
        modEventBus.addListener(BlastFogPayload::register);
        modEventBus.addListener(BlastEffectsPayload::register);
        modEventBus.addListener(BlastGloomPayload::register);
        modEventBus.addListener(CreativeNukePayload::register);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            CreativeNukeBlock.setPanelOpener(CreativeNukeClient::openPanel);
            modEventBus.addListener(GloomOverworldEffects::register);
            NeoForge.EVENT_BUS.addListener(BlastEffectsClient::onCameraAngles);
            NeoForge.EVENT_BUS.addListener(BlastEffectsClient::onRenderGui);
            NeoForge.EVENT_BUS.addListener(BlastEffectsClient::onPlaySound);
            NeoForge.EVENT_BUS.addListener(BlastFogClient::onRenderFog);
            NeoForge.EVENT_BUS.addListener(BlastFogClient::onFogColor);
            NeoForge.EVENT_BUS.addListener(BlastGloomClient::onFogColor);
            NeoForge.EVENT_BUS.addListener(BlastGloomClient::onClientTick);
            NeoForge.EVENT_BUS.addListener(DevAutoJoin::onScreenOpening);
        }
        NeoForge.EVENT_BUS.addListener(NukeDetonation::onLevelTick);
        NeoForge.EVENT_BUS.addListener(NukeDetonation::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(BlastDebris::onLevelTick);
        NeoForge.EVENT_BUS.addListener(BlastDebris::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(Tsunami::onLevelTick);
        NeoForge.EVENT_BUS.addListener(Tsunami::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(TntIgnition::onDetonate);
        NeoForge.EVENT_BUS.addListener(CraterDestruction::onLevelTick);
        NeoForge.EVENT_BUS.addListener(CraterDestruction::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(BlastFires::onLevelTick);
        NeoForge.EVENT_BUS.addListener(BlastFires::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(BlastAftereffects::onLevelTick);
        NeoForge.EVENT_BUS.addListener(BlastAftereffects::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(MushroomCloud::onLevelTick);
        NeoForge.EVENT_BUS.addListener(MushroomCloud::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(FalloutGeiger::onLevelTick);
        NeoForge.EVENT_BUS.addListener(FalloutGeiger::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(FalloutGeiger::onPlayerDeath);
        NeoForge.EVENT_BUS.addListener(FalloutGeiger::onPlayerLoggedOut);
        NeoForge.EVENT_BUS.addListener(FalloutGeiger::onServerStopped);
        LOGGER.info("Ultrasplosive loaded");
    }
}
