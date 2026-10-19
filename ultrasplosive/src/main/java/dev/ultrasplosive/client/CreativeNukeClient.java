package dev.ultrasplosive.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;

/**
 * Client-only entry points for the bombs' control panels (the creative Fat Man's, the seeker's and Sundial's),
 * kept out of the block classes so the server never loads client classes.
 */
public final class CreativeNukeClient {
    private CreativeNukeClient() {
    }

    public static void openPanel(BlockPos anchor) {
        open(new CreativeNukeScreen(anchor));
    }

    public static void openSeekerPanel(BlockPos pos) {
        open(new SeekerScreen(pos));
    }

    public static void openSundialPanel(BlockPos anchor) {
        open(new SundialScreen(anchor));
    }

    private static void open(Screen screen) {
        //? if >=26.2 {
        /*Minecraft.getInstance().gui.setScreen(screen);
        *///?} else {
        Minecraft.getInstance().setScreen(screen);
        //?}
    }
}
