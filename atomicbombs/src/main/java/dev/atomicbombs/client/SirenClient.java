package dev.atomicbombs.client;

import dev.atomicbombs.network.SirenPayload;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;

/** The bombs' sirens, one sound per bomb, so the server can stop one without silencing the rest. */
public final class SirenClient {
    /** Each sounding siren by the position of its bomb. */
    private static final Map<BlockPos, SoundInstance> SOUNDING = new HashMap<>();

    private SirenClient() {
    }

    /** Starts a bomb's siren over, or stops it. */
    public static void receive(SirenPayload payload) {
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        SoundInstance current = SOUNDING.remove(payload.at());
        if (current != null) {
            sounds.stop(current);
        }
        if (payload.playing()) {
            SoundInstance siren = new SimpleSoundInstance(payload.sound().value(), SoundSource.BLOCKS, payload.volume(), 1.0F,
                SoundInstance.createUnseededRandom(), payload.at());
            SOUNDING.put(payload.at(), siren);
            sounds.play(siren);
        }
    }

    /** Forgets every siren, as the sound engine drops them all when the player leaves a level. */
    public static void forget() {
        SOUNDING.clear();
    }
}
