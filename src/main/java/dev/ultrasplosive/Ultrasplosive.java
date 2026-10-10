package dev.ultrasplosive;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(Ultrasplosive.MOD_ID)
public final class Ultrasplosive {
    public static final String MOD_ID = "ultrasplosive";
    private static final Logger LOGGER = LogUtils.getLogger();

    public Ultrasplosive() {
        LOGGER.info("Ultrasplosive loaded");
    }
}
