package dev.ultrasplosive;

import com.mojang.logging.LogUtils;
import dev.ultrasplosive.block.TntIgnition;
import dev.ultrasplosive.detonation.BlastSavedData;
import dev.ultrasplosive.detonation.LevelTasks;
import dev.ultrasplosive.network.ModNetwork;
import dev.ultrasplosive.radiation.FalloutGeiger;
import dev.ultrasplosive.registry.ModBlockEntities;
import dev.ultrasplosive.registry.ModBlocks;
import dev.ultrasplosive.registry.ModEffects;
import dev.ultrasplosive.registry.ModParticles;
import dev.ultrasplosive.registry.ModSounds;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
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
        modEventBus.addListener(ModNetwork::register);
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
