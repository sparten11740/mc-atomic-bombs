package dev.atomicbombs.detonation;

import java.util.Optional;
import java.util.function.ToDoubleFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.BedRule;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeMap;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.attribute.modifier.ColorModifier;
import net.minecraft.world.attribute.modifier.FloatModifier;
import net.minecraft.world.attribute.modifier.FloatWithAlpha;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.Level;
import net.minecraft.world.timeline.Timelines;

/**
 * The nuclear winter as environment attributes (1.21.11 on), laid over the weather the way a thunderstorm is
 * (EnvironmentAttributeSystemMixin adds it to every level, client and server). At full strength:
 * <ul>
 *   <li>the sky is a dead grey-black, the clouds black and hanging low, sunrise and sunset almost gone, no stars;</li>
 *   <li>daylight barely reaches the ground, so in the middle of the day it is as dark as a stormy night, and the
 *       monsters that spawn in the dark spawn at noon too;</li>
 *   <li>with no sun to burn them, zombies and skeletons walk about all day;</li>
 *   <li>no bed skips the night any more: there is no tomorrow to wake up to (beds still set the spawn point);</li>
 *   <li>villagers huddle at the bell all day, and no raids or patrols come;</li>
 *   <li>no music plays; bees stay in their hives and snow golems never melt.</li>
 * </ul>
 * Every value blends in with the winter's strength, so the sky darkens as the soot spreads and clears once lifted.
 * The sky itself is drawn over by the soot sky (SootSkyClient) as it closes over; the sky colours here still tint the
 * fog the land fades into, and the game's clouds fade out under the soot.
 *
 * <p>Before it, for the first few minutes, the firestorm: the whole sky glows ember-orange over the burning land and
 * daylight turns the colour of fire, then fades into the black.
 */
public final class NuclearWinterAttributes {
    // 26.3 keeps the colours as vectors, with modifiers for colours with and without alpha; the values are the same.
    private static final EnvironmentAttributeMap WINTER = EnvironmentAttributeMap.builder()
        //? if >=26.3 {
        /*.modify(EnvironmentAttributes.SKY_COLOR, ColorModifier.BLEND_TO_GRAY_RGB, new ColorModifier.BlendToGray(0.07F, 0.97F))
        .modify(EnvironmentAttributes.FOG_COLOR, ColorModifier.MULTIPLY_RGB, ARGB.vector3fFromRGB24(ARGB.colorFromFloat(1.0F, 0.2F, 0.2F, 0.21F)))
        .modify(EnvironmentAttributes.CLOUD_COLOR, ColorModifier.BLEND_TO_GRAY_ARGB, new ColorModifier.BlendToGray(0.03F, 0.98F))
        *///?} else {
        .modify(EnvironmentAttributes.SKY_COLOR, ColorModifier.BLEND_TO_GRAY, new ColorModifier.BlendToGray(0.07F, 0.97F))
        .modify(EnvironmentAttributes.FOG_COLOR, ColorModifier.MULTIPLY_RGB, ARGB.colorFromFloat(1.0F, 0.2F, 0.2F, 0.21F))
        .modify(EnvironmentAttributes.CLOUD_COLOR, ColorModifier.BLEND_TO_GRAY, new ColorModifier.BlendToGray(0.03F, 0.98F))
        //?}
        .set(EnvironmentAttributes.CLOUD_HEIGHT, 150.0F)
        //? if >=26.3 {
        /*.modify(EnvironmentAttributes.SUNRISE_SUNSET_COLOR, ColorModifier.MULTIPLY_ARGB,
            ARGB.vector4fFromARGB32(ARGB.colorFromFloat(0.15F, 0.3F, 0.25F, 0.2F)))
        *///?} else {
        .modify(EnvironmentAttributes.SUNRISE_SUNSET_COLOR, ColorModifier.MULTIPLY_ARGB, ARGB.colorFromFloat(0.15F, 0.3F, 0.25F, 0.2F))
        //?}
        .set(EnvironmentAttributes.STAR_BRIGHTNESS, 0.0F)
        .modify(EnvironmentAttributes.SKY_LIGHT_LEVEL, FloatModifier.ALPHA_BLEND, new FloatWithAlpha(0.0F, 0.8F))
        //? if >=26.3 {
        /*.modify(EnvironmentAttributes.SKY_LIGHT_COLOR, ColorModifier.ALPHA_BLEND_RGB,
            ARGB.vector4fFromARGB32(ARGB.color(0.75F, Timelines.NIGHT_SKY_LIGHT_COLOR)))
        *///?} else {
        .modify(EnvironmentAttributes.SKY_LIGHT_COLOR, ColorModifier.ALPHA_BLEND, ARGB.color(0.75F, Timelines.NIGHT_SKY_LIGHT_COLOR))
        //?}
        .modify(EnvironmentAttributes.SKY_LIGHT_FACTOR, FloatModifier.ALPHA_BLEND, new FloatWithAlpha(0.1F, 0.8F))
        .set(EnvironmentAttributes.MONSTERS_BURN, false)
        // 26.3 splits a bed's exploding into blowing up on use and on leaving it.
        //? if >=26.3 {
        /*.set(EnvironmentAttributes.BED_RULE, new BedRule(BedRule.Rule.NEVER, BedRule.Rule.ALWAYS, false, false,
            Optional.of(Component.translatable("atomicbombs.no_tomorrow"))))
        *///?} else {
        .set(EnvironmentAttributes.BED_RULE, new BedRule(BedRule.Rule.NEVER, BedRule.Rule.ALWAYS, false,
            Optional.of(Component.translatable("atomicbombs.no_tomorrow"))))
        //?}
        .set(EnvironmentAttributes.VILLAGER_ACTIVITY, Activity.MEET)
        .set(EnvironmentAttributes.BABY_VILLAGER_ACTIVITY, Activity.MEET)
        .set(EnvironmentAttributes.CAN_START_RAID, false)
        .set(EnvironmentAttributes.CAN_PILLAGER_PATROL_SPAWN, false)
        .set(EnvironmentAttributes.MUSIC_VOLUME, 0.0F)
        .set(EnvironmentAttributes.BEES_STAY_IN_HIVE, true)
        .set(EnvironmentAttributes.SNOW_GOLEM_MELTS, false)
        .build();
    private static final EnvironmentAttributeMap FIRESTORM = EnvironmentAttributeMap.builder()
        //? if >=26.3 {
        /*.modify(EnvironmentAttributes.SKY_COLOR, ColorModifier.ALPHA_BLEND_RGB, ARGB.vector4fFromARGB32(ARGB.color(0.85F, 0x8A2C0C)))
        .modify(EnvironmentAttributes.FOG_COLOR, ColorModifier.ALPHA_BLEND_RGB, ARGB.vector4fFromARGB32(ARGB.color(0.85F, 0x6E2A10)))
        .set(EnvironmentAttributes.CLOUD_COLOR, ARGB.vector4fFromARGB32(ARGB.color(255, 170, 64, 24)))
        .modify(EnvironmentAttributes.SKY_LIGHT_COLOR, ColorModifier.ALPHA_BLEND_RGB, ARGB.vector4fFromARGB32(ARGB.color(0.7F, 0xFF7A3A)))
        *///?} else {
        .modify(EnvironmentAttributes.SKY_COLOR, ColorModifier.ALPHA_BLEND, ARGB.color(0.85F, 0x8A2C0C))
        .modify(EnvironmentAttributes.FOG_COLOR, ColorModifier.ALPHA_BLEND, ARGB.color(0.85F, 0x6E2A10))
        .set(EnvironmentAttributes.CLOUD_COLOR, ARGB.color(255, 170, 64, 24))
        .modify(EnvironmentAttributes.SKY_LIGHT_COLOR, ColorModifier.ALPHA_BLEND, ARGB.color(0.7F, 0xFF7A3A))
        //?}
        .build();
    /**
     * The soot sky (SootSkyClient) is the cloud now: the game's clouds thin out as it closes over and are gone, not
     * drawn at all, once it covers the sky.
     */
    private static final EnvironmentAttributeMap SOOT = EnvironmentAttributeMap.builder()
        //? if >=26.3 {
        /*.modify(EnvironmentAttributes.CLOUD_COLOR, ColorModifier.MULTIPLY_ARGB, ARGB.vector4fFromARGB32(ARGB.color(0.0F, 0xFFFFFF)))
        *///?} else {
        .modify(EnvironmentAttributes.CLOUD_COLOR, ColorModifier.MULTIPLY_ARGB, ARGB.color(0.0F, 0xFFFFFF))
        //?}
        .build();
    /** The firestorm flares up over this many ticks, burns for FIRESTORM_TICKS, then fades over as long again. */
    private static final int FIRESTORM_RISE_TICKS = 60;
    private static final int FIRESTORM_TICKS = 20 * 120;

    private NuclearWinterAttributes() {
    }

    public static void addLayers(EnvironmentAttributeSystem.Builder builder, Level level) {
        addLayers(builder, WINTER, NuclearWinter::strength, level);
        addLayers(builder, FIRESTORM, NuclearWinterAttributes::firestorm, level);
        addLayers(builder, SOOT, NuclearWinter::skyCover, level);
    }

    /** 0..1: how fiercely the firestorm glows in a level now. */
    private static double firestorm(Level level) {
        long age = NuclearWinter.ageTicks(level);
        if (age < 0) {
            return 0.0;
        }
        double rise = Math.min(1.0, age / (double) FIRESTORM_RISE_TICKS);
        return rise * Mth.clamp(2.0 - age / (double) FIRESTORM_TICKS, 0.0, 1.0);
    }

    private static void addLayers(EnvironmentAttributeSystem.Builder builder, EnvironmentAttributeMap map, ToDoubleFunction<Level> strength,
        Level level) {
        for (EnvironmentAttribute<?> attribute : map.keySet()) {
            addLayer(builder, map, attribute, strength, level);
        }
    }

    private static <Value> void addLayer(EnvironmentAttributeSystem.Builder builder, EnvironmentAttributeMap map, EnvironmentAttribute<Value> attribute,
        ToDoubleFunction<Level> strength, Level level) {
        EnvironmentAttributeMap.Entry<Value, ?> entry = map.get(attribute);
        if (entry == null) {
            return;
        }
        builder.addTimeBasedLayer(attribute, (value, cacheTickId) -> {
            float amount = (float) strength.applyAsDouble(level);
            return amount > 0 ? attribute.type().stateChangeLerp().apply(amount, value, entry.applyModifier(value)) : value;
        });
    }
}
