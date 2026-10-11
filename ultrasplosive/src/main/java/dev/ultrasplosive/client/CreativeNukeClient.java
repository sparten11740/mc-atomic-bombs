package dev.ultrasplosive.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** Client-only entry points, kept out of the block class so the server never loads client classes. */
public final class CreativeNukeClient {
    private CreativeNukeClient() {
    }

    public static void openPanel(BlockPos anchor) {
        Minecraft.getInstance().setScreen(new CreativeNukeScreen(anchor));
    }
}
