package dev.ultrasplosive.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/**
 * Client-only entry points for the bombs' control panels (the creative Fat Man's and the seeker's), kept out of the
 * block classes so the server never loads client classes.
 */
public final class CreativeNukeClient {
    private CreativeNukeClient() {
    }

    public static void openPanel(BlockPos anchor) {
        Minecraft.getInstance().setScreen(new CreativeNukeScreen(anchor));
    }

    public static void openSeekerPanel(BlockPos pos) {
        Minecraft.getInstance().setScreen(new SeekerScreen(pos));
    }
}
