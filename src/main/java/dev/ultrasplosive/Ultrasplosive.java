package dev.ultrasplosive;

import com.mojang.logging.LogUtils;
import dev.ultrasplosive.block.ModBlocks;
import dev.ultrasplosive.block.TntIgnition;
import dev.ultrasplosive.explosion.CraterDestruction;
import dev.ultrasplosive.sound.ModSounds;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(Ultrasplosive.MOD_ID)
public final class Ultrasplosive {
    public static final String MOD_ID = "ultrasplosive";
    private static final Logger LOGGER = LogUtils.getLogger();

    public Ultrasplosive(IEventBus modEventBus) {
        ModBlocks.register(modEventBus);
        ModSounds.register(modEventBus);
        NeoForge.EVENT_BUS.addListener(TntIgnition::onDetonate);
        NeoForge.EVENT_BUS.addListener(CraterDestruction::onLevelTick);
        LOGGER.info("Ultrasplosive loaded");
    }
}
