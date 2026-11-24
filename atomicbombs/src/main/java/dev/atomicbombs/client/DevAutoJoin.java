package dev.atomicbombs.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.realmsclient.client.RealmsClient;
import dev.atomicbombs.platform.Platform;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.main.GameConfig;
import net.minecraft.client.quickplay.QuickPlay;
import org.slf4j.Logger;

/**
 * Development convenience: if the instance has a {@code config/atomicbombs-dev.json} naming a world under
 * {@code autoJoinWorld}, the game skips the title screen and loads that world the first time the title screen
 * would appear. Lets an automated play-test land straight in a test world. {@code keepRunningUnfocused} (default on)
 * stops single-player from pausing when the window loses focus, {@code fullscreen} (true/false) forces the
 * window into or out of fullscreen. Does nothing without the file.
 */
public final class DevAutoJoin {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The dev config's file name, in the config folder. */
    private static final String FILE_NAME = "atomicbombs-dev.json";
    /** Whether the first title screen has been seen, so leaving a world for the title screen stays there. */
    private static boolean attempted;

    private DevAutoJoin() {
    }

    /** The first time the title screen opens, applies the dev config and joins its world, if there is one. */
    public static void onScreenOpening(Screen screen) {
        if (attempted || !(screen instanceof TitleScreen)) {
            return;
        }
        attempted = true;
        Path file = Platform.configDir().resolve(FILE_NAME);
        if (!Files.exists(file)) {
            return;
        }
        String world;
        boolean keepRunning;
        Boolean fullscreen;
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            world = json.has("autoJoinWorld") ? json.get("autoJoinWorld").getAsString() : "";
            keepRunning = !json.has("keepRunningUnfocused") || json.get("keepRunningUnfocused").getAsBoolean();
            fullscreen = json.has("fullscreen") ? json.get("fullscreen").getAsBoolean() : null;
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("Could not read {}", file, exception);
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (keepRunning) {
            // An automated test drives the game from another window; single-player must not pause and pop the
            // menu every time the window loses focus.
            minecraft.options.pauseOnLostFocus = false;
            LOGGER.info("Dev config: game keeps running when unfocused");
        }
        // 26.3's window keeps whether it is fullscreen to itself; the option says what it was last asked to be.
        //? if >=26.3 {
        /*if (fullscreen != null && minecraft.options.fullscreen().get() != fullscreen) {
        *///?} else {
        if (fullscreen != null && minecraft.getWindow().isFullscreen() != fullscreen) {
        //?}
            // Setting the option is what flips the window: its change callback toggles fullscreen and the window
            // applies the new mode on the next frame. Saving persists it, so the next launch starts that way.
            minecraft.options.fullscreen().set(fullscreen);
            minecraft.options.save();
            LOGGER.info("Dev config: switched to {}", fullscreen ? "fullscreen" : "windowed");
        }
        if (world.isBlank()) {
            return;
        }
        LOGGER.info("Auto-joining world '{}' as configured in {}", world, file);
        // Deferred to the next frame: connecting right here would load the world inside the title screen's own
        // setScreen, which then finishes by putting the title screen over the loading screen.
        //? if >=1.21.6 {
        /*minecraft.schedule(() -> QuickPlay.connect(minecraft, new GameConfig.QuickPlaySinglePlayerData(world), RealmsClient.getOrCreate(minecraft)));
        *///?} else {
        minecraft.tell(() -> QuickPlay.connect(minecraft, new GameConfig.QuickPlayData(null, world, null, null), RealmsClient.create(minecraft)));
        //?}
    }
}
