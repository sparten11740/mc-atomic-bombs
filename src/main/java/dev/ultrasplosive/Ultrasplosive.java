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
import dev.ultrasplosive.explosion.FalloutGeiger;
import dev.ultrasplosive.explosion.BlastSavedData;
import dev.ultrasplosive.explosion.LevelTasks;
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
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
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
        // LevelTasks is generic, so its listeners name their event type for the compiler.
        NeoForge.EVENT_BUS.addListener(LevelTickEvent.Post.class, LevelTasks::onLevelTick);
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, LevelTasks::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(BlastSavedData::onLevelLoad);
        NeoForge.EVENT_BUS.addListener(TntIgnition::onDetonate);

        NeoForge.EVENT_BUS.addListener(FalloutGeiger::onLevelTick);
        NeoForge.EVENT_BUS.addListener(FalloutGeiger::onPlayerDeath);
        NeoForge.EVENT_BUS.addListener(FalloutGeiger::onPlayerLoggedOut);
        NeoForge.EVENT_BUS.addListener(FalloutGeiger::onServerStopped);
        LOGGER.info("Ultrasplosive loaded");
    }
}
