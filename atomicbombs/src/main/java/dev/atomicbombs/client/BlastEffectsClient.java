package dev.atomicbombs.client;

import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.network.BlastEffectsPayload;
import dev.atomicbombs.registry.ModEffects;
import dev.atomicbombs.registry.ModSounds;
import dev.atomicbombs.util.ClientClock;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
//? if >=1.21.6
/*import net.minecraft.client.renderer.RenderPipelines;*/
//? if <1.21.6
import com.mojang.blaze3d.systems.RenderSystem;

public final class BlastEffectsClient {
    private static final int SHAKE_TICKS = 90;
    /** Sundial's shake: half a minute of violent shaking that settles into a long roll. */
    static final int HEAVY_SHAKE_TICKS = 20 * 30;
    /** How much wider Sundial's shake swings than a Fat Man's at the same intensity. */
    private static final float HEAVY_SHAKE_SCALE = 3.0F;
    /** Sundial's flash fades this many times slower. */
    private static final int HEAVY_FLASH_STRETCH = 3;
    /** The furthest the shake turns the camera, in degrees: only Sundial's heavy shake comes near it. */
    private static final double MAX_SHAKE = 16.0;
    private static final double MAX_ROLL = 9.0;
    private static final int FLASH_TICKS = 45;
    private static final int SECOND_FLASH_START = 22;
    private static final int SECOND_FLASH_TICKS = 30;
    // The wash is capped just short of opaque so the fireball and shockwave stay visible through it, but it is
    // meant to be blinding: a nuclear flash is the one part of the event nobody fails to notice.
    private static final float FLASH_MIN_ALPHA = 0.55F;
    private static final float FLASH_MAX_ALPHA = 0.95F;
    // Deafening: shake intensity at or above this (roughly within 40% of the shake radius) rings the ears.
    private static final float DEAFEN_THRESHOLD = 0.6F;
    private static final int DEAFEN_TICKS = 160;
    /** Sundial alone stacks four: Gnomon's flash, Sundial's, the blast's own shake and the heavy quake. */
    private static final int MAX_EFFECTS = 8;
    /**
     * The fireball burned into the eye: once the flash clears, a dark blot hangs in the middle of the view and
     * spreads as it fades, for a quarter of a minute, after Sundial too: any longer, or any darker, and it hides the
     * very blast it was burned by. Drawn with the sky fireball's soft glow sprite, tinted.
     */
    private static final int BURN_TICKS = 20 * 14;
    private static final float BURN_MIN_FLASH = 0.3F;
    private static final float BURN_PEAK_ALPHA = 0.4F;
    /** The blot's size as the burn first shows, as a share of the shorter screen edge; it spreads by half again. */
    private static final float BURN_SIZE = 0.4F;
    private static final ResourceLocation BURN_SPRITE =
        ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "textures/environment/celestial/sundial_fireball.png");
    private static final int BURN_SPRITE_SIZE = 64;
    private static final List<Effect> EFFECTS = new ArrayList<>();
    private static Effect burn;

    /** The level the effects belong to; see {@link #currentLevel}. */
    private static ClientLevel activeLevel;
    /** 0..1 strength of the flash this frame; the lightmap hook blows the world out white with it. */
    private static float currentFlash;
    private static long deafUntil;
    private static float deafStrength;

    private BlastEffectsClient() {
    }

    public static void receive(BlastEffectsPayload payload) {
        ClientLevel level = currentLevel();
        if (level == null) {
            return;
        }
        if (EFFECTS.size() == MAX_EFFECTS) {
            EFFECTS.removeFirst();
        }
        Effect effect = new Effect(ClientClock.ticks(level), Mth.clamp(payload.intensity(), 0.0F, 1.0F),
            Mth.clamp(payload.flash(), 0.0F, 1.0F), payload.heavy());
        EFFECTS.add(effect);
        // A bright enough flash leaves its mark on the eye; a brighter one replaces a fainter one still fading.
        if (effect.flash >= BURN_MIN_FLASH && (burn == null || effect.flash >= burn.flash || burnRemaining(ClientClock.ticks(level)) <= 0)) {
            burn = effect;
        }

        // Close enough and the blast takes your hearing for a while: a ring, and everything else muffled.
        if (payload.intensity() >= DEAFEN_THRESHOLD) {
            float strength = Math.min(1.0F, (payload.intensity() - DEAFEN_THRESHOLD) / (1.0F - DEAFEN_THRESHOLD) + 0.35F);
            long until = ClientClock.ticks(level) + (long) (DEAFEN_TICKS * strength);
            // A weaker second blast neither cuts the ringing short nor turns it down.
            if (until > deafUntil) {
                deafUntil = until;
                deafStrength = strength;
            }
            Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.NUKE_TINNITUS.get(), 1.0F, 0.35F + 0.5F * strength));
        }
    }

    /**
     * Every other sound that starts while deafened arrives quiet and dull. Sounds the game keeps a handle on are left
     * alone: the engine ticks, stops and re-queues them by instance, which a wrapper would break (a looping elytra
     * wind that never stops, a record that plays on after its jukebox is gone). Returns the sound to play instead.
     */
    public static SoundInstance onPlaySound(SoundInstance sound) {
        ClientLevel level = currentLevel();
        if (level == null || deafUntil <= ClientClock.ticks(level)) {
            return sound;
        }
        if (sound instanceof TickableSoundInstance || sound instanceof MuffledSound || sound.isLooping() || sound.getDelay() > 0) {
            return sound;
        }
        SoundSource source = sound.getSource();
        // The ringing itself, and Sundial's roar, which is meant to be felt through the deafness rather than lost in it.
        //? if >=1.21.11 {
        /*boolean exempt = sound.getIdentifier().equals(ModSounds.NUKE_TINNITUS.get().location())
            || sound.getIdentifier().equals(ModSounds.SUNDIAL_BLAST.get().location());
        *///?} else {
        boolean exempt = sound.getLocation().equals(ModSounds.NUKE_TINNITUS.get().getLocation())
            || sound.getLocation().equals(ModSounds.SUNDIAL_BLAST.get().getLocation());
        //?}
        if (source == SoundSource.MUSIC || source == SoundSource.RECORDS || exempt) {
            return sound;
        }
        float remaining = Math.min(1.0F, (deafUntil - ClientClock.ticks(level)) / (float) DEAFEN_TICKS);
        float muffle = Mth.clamp(deafStrength * Math.min(1.0F, remaining * 1.5F), 0.0F, 1.0F);
        if (muffle <= 0.02F) {
            return sound;
        }
        return new MuffledSound(sound, 1.0F - 0.75F * muffle, 1.0F - 0.15F * muffle);
    }

    /** How far the shake turns the camera this frame, in degrees, on top of where it is looking. */
    public record CameraShake(float yaw, float pitch, float roll) {
        public static final CameraShake NONE = new CameraShake(0, 0, 0);
    }

    public static CameraShake cameraShake(double partialTick) {
        ClientLevel level = currentLevel();
        if (level == null) {
            return CameraShake.NONE;
        }
        double now = ClientClock.time(level, partialTick);
        double yaw = 0;
        double pitch = 0;
        double roll = 0;
        for (Effect effect : EFFECTS) {
            double elapsed = now - effect.started;
            int duration = effect.shakeTicks();
            if (elapsed >= 0 && elapsed < duration) {
                // Sundial's shake is wider, and surging.
                double amplitude = effect.heavy
                    ? HEAVY_SHAKE_SCALE * heavyShake(elapsed, effect.intensity)
                    : shake(elapsed, effect.intensity, duration);
                // Two frequencies per axis: a heavy sway with a fast rattle riding on it.
                yaw += (Math.sin(elapsed * 1.8) * 3.2 + Math.sin(elapsed * 5.1) * 0.9) * amplitude;
                pitch += (Math.sin(elapsed * 2.2) * 2.6 + Math.sin(elapsed * 6.3) * 0.8) * amplitude;
                roll += (Math.sin(elapsed * 1.4) * 1.3 + Math.sin(elapsed * 4.4) * 0.4) * amplitude;
            }
        }
        return new CameraShake((float) Mth.clamp(yaw, -MAX_SHAKE, MAX_SHAKE), (float) Mth.clamp(pitch, -MAX_SHAKE, MAX_SHAKE),
            (float) Mth.clamp(roll, -MAX_ROLL, MAX_ROLL));
    }

    /**
     * How hard a shake of an intensity is still shaking after `elapsed` of its `duration` ticks: even the edge of
     * the shake radius gets a solid jolt, and the decay is slow at first, then quick.
     */
    private static double shake(double elapsed, float intensity, int duration) {
        return (0.35 + 0.65 * intensity) * Math.pow(1 - elapsed / duration, 1.3);
    }

    /**
     * The same for Sundial's heavy shake, which heaves in waves as the quake rolls through; the quake's sound
     * (SundialQuakeSound) follows this envelope too, so what is heard is what is felt.
     */
    static double heavyShake(double elapsed, float intensity) {
        return shake(elapsed, intensity, HEAVY_SHAKE_TICKS) * (0.7 + 0.3 * Math.sin(elapsed * 0.21) * Math.sin(elapsed * 0.067));
    }

    /** Drawn over the rest of the HUD. */
    public static void onRenderGui(GuiGraphics graphics, DeltaTracker deltaTracker) {
        ClientLevel level = currentLevel();
        if (level == null) {
            return;
        }
        long now = ClientClock.ticks(level);
        float whiteness = 0;
        for (Iterator<Effect> iterator = EFFECTS.iterator(); iterator.hasNext();) {
            Effect effect = iterator.next();
            long elapsed = now - effect.started;
            // Sundial's flash plays out the same, only slower.
            float time = effect.heavy ? elapsed / (float) HEAVY_FLASH_STRETCH : elapsed;
            if (elapsed >= effect.shakeTicks()) {
                iterator.remove();
            } else if (effect.flash > 0 && elapsed >= 0) {
                float peak = FLASH_MIN_ALPHA + (FLASH_MAX_ALPHA - FLASH_MIN_ALPHA) * effect.flash;
                if (time < FLASH_TICKS) {
                    // Hard initial hit that holds for a few ticks, then clears, leaving a glare for the rest.
                    float fade = 1 - time / FLASH_TICKS;
                    whiteness = Math.max(whiteness, peak * fade * Mth.sqrt(fade));
                }
                if (time >= SECOND_FLASH_START && time < SECOND_FLASH_START + SECOND_FLASH_TICKS) {
                    // The double flash: the shock front hides the fireball for a moment, then it blazes again.
                    float t = (time - SECOND_FLASH_START) / SECOND_FLASH_TICKS;
                    float pulse = Mth.sin(t * Mth.PI);
                    whiteness = Math.max(whiteness, peak * 0.6F * pulse * pulse);
                }
            }
        }
        currentFlash = Mth.clamp(whiteness / FLASH_MAX_ALPHA, 0.0F, 1.0F);
        Minecraft minecraft = Minecraft.getInstance();
        int width = minecraft.getWindow().getGuiScaledWidth();
        int height = minecraft.getWindow().getGuiScaledHeight();
        if (whiteness > 0) {
            int alpha = Math.min((int) (FLASH_MAX_ALPHA * 255), (int) (whiteness * 255));
            graphics.fill(0, 0, width, height, (alpha << 24) | 0xFFFFFF);
        }
        double frameTime = ClientClock.time(level, deltaTracker.getGameTimeDeltaPartialTick(false));
        drawBurn(graphics, frameTime, width, height);

        // Gloom under the cloud: a dusty brown vignette on top of the dimmed lightmap.
        float gloom = BlastGloomClient.strength(minecraft.gameRenderer.getMainCamera().getPosition());
        if (gloom > 0) {
            vignette(graphics, width, height, 0x2A1E14, 0.55F * gloom, 0.12F * gloom, 3);
        }

        // Radiation sickness: a faint sickly green at the very edges that pulses harder with the stage. Kept
        // narrow and thin on purpose: it has to be noticeable without washing the whole view green.
        MobEffectInstance radiation = minecraft.player != null ? minecraft.player.getEffect(ModEffects.RADIATION.holder()) : null;
        if (radiation != null) {
            float stage = radiation.getAmplifier() + 1;
            // The phase is wrapped in double precision: as a float, game time loses its fraction after ~10 days.
            double phase = frameTime * 0.25 % Mth.TWO_PI;
            float pulse = 0.85F + 0.15F * Mth.sin((float) phase);
            vignette(graphics, width, height, 0x3CFF2A, (0.06F + 0.045F * stage) * pulse, 0.006F * stage, 5);
        }
    }

    public static float flashLight() {
        return currentFlash;
    }

    private static double burnRemaining(double now) {
        return burn == null ? 0 : burn.started + BURN_TICKS - now;
    }

    /**
     * The afterimage: hidden behind the flash at first, then a blot of the fireball's shape in the middle of the
     * view, pale violet turning to deep purple, spreading and thinning until it is gone.
     */
    private static void drawBurn(GuiGraphics graphics, double now, int width, int height) {
        if (burn == null) {
            return;
        }
        double elapsed = now - burn.started;
        if (elapsed < 0 || elapsed >= BURN_TICKS) {
            burn = null;
            return;
        }
        float t = (float) (elapsed / BURN_TICKS);
        // Rises as the white clears over the first tenth, then fades, slowly at first.
        float envelope = t < 0.1F ? t / 0.1F : (float) Math.pow(1.0 - (t - 0.1F) / 0.9F, 1.6);
        // Inside the fireball the fire is all there is to see; the burn shows once it has died down.
        float alpha = BURN_PEAK_ALPHA * burn.flash * envelope * (1.0F - FireballClient.presence());
        if (alpha <= 0.01F) {
            return;
        }
        int rgb = PanelArt.blend(0x9C84E0, 0x160826, Math.min(1.0F, t * 2.5F)) & 0xFFFFFF;
        int size = (int) (Math.min(width, height) * BURN_SIZE * (1.0F + 0.5F * t));
        blitScaled(graphics, BURN_SPRITE, (width - size) / 2, (height - size) / 2, size, (int) (alpha * 255) << 24 | rgb);
    }

    /** A whole texture, drawn at a size of its own and tinted with an ARGB colour. */
    private static void blitScaled(GuiGraphics graphics, ResourceLocation texture, int x, int y, int size, int color) {
        //? if >=1.21.6 {
        /*graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0.0F, 0.0F, size, size,
            BURN_SPRITE_SIZE, BURN_SPRITE_SIZE, BURN_SPRITE_SIZE, BURN_SPRITE_SIZE, color);
        *///?} else {
        // This blit does not blend by itself, so without this the tint's alpha would be ignored.
        RenderSystem.enableBlend();
        graphics.setColor((color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F, (color >>> 24) / 255.0F);
        graphics.blit(texture, x, y, size, size, 0.0F, 0.0F, BURN_SPRITE_SIZE, BURN_SPRITE_SIZE, BURN_SPRITE_SIZE, BURN_SPRITE_SIZE);
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
        //?}
    }

    /**
     * Darkens the edges of the screen toward a colour, with a faint even tint over everything. The band is the
     * shorter screen edge divided by bandDivisor: 3 reaches well into the view, 5 hugs the edges.
     */
    private static void vignette(GuiGraphics graphics, int width, int height, int rgb, float edgeAlpha, float fillAlpha, int bandDivisor) {
        float alpha = Mth.clamp(edgeAlpha, 0.0F, 1.0F);
        int edge = (int) (alpha * 255) << 24 | rgb;
        int clear = rgb;
        int band = Math.max(24, Math.min(width, height) / bandDivisor);
        // fillGradient only fades top to bottom, so the side bands are built from slices with stepped alpha.
        graphics.fillGradient(0, 0, width, band, edge, clear);
        graphics.fillGradient(0, height - band, width, height, clear, edge);
        int slices = 16;
        for (int i = 0; i < slices; i++) {
            float inner = (i + 1) / (float) slices;
            int sliceAlpha = (int) (alpha * (1 - inner) * 255);
            if (sliceAlpha <= 0) {
                continue;
            }
            int color = sliceAlpha << 24 | rgb;
            int x0 = band * i / slices;
            int x1 = band * (i + 1) / slices;
            graphics.fill(x0, 0, x1, height, color);
            graphics.fill(width - x1, 0, width - x0, height, color);
        }
        if (fillAlpha > 0) {
            graphics.fill(0, 0, width, height, (int) (fillAlpha * 255) << 24 | rgb);
        }
    }

    /** The level the effects belong to; switching worlds or dimensions drops them, deafness included. */
    private static ClientLevel currentLevel() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != activeLevel) {
            EFFECTS.clear();
            burn = null;
            deafUntil = 0;
            deafStrength = 0;
            activeLevel = level;
        }
        return level;
    }

    private record Effect(long started, float intensity, float flash, boolean heavy) {
        int shakeTicks() {
            return heavy ? HEAVY_SHAKE_TICKS : SHAKE_TICKS;
        }
    }
}
