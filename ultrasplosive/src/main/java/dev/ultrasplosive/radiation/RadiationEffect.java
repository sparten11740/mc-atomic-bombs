package dev.ultrasplosive.radiation;

import dev.ultrasplosive.Ultrasplosive;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
//? if >=1.21.2
/*import net.minecraft.server.level.ServerLevel;*/

/**
 * Radiation sickness from fallout. Dose is tracked by the fallout zone; this effect is what the dose does:
 * <ul>
 *   <li>level I: the Geiger counter screams and the screen goes green, hunger drains a little faster;</li>
 *   <li>level II: as above plus damage every four seconds;</li>
 *   <li>level III: damage every second and a half.</li>
 * </ul>
 * Armour does not help (the damage type bypasses it); distance does.
 */
public final class RadiationEffect extends MobEffect {
    private static final ResourceKey<DamageType> DAMAGE_TYPE =
        ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "radiation"));

    public RadiationEffect() {
        super(MobEffectCategory.HARMFUL, 0x7CFF3A);
    }

    @Override
    //? if >=1.21.2 {
    /*public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
    *///?} else {
    public boolean applyEffectTick(LivingEntity entity, int amplifier) {
    //?}
        if (entity instanceof Player player) {
            if (player.getAbilities().invulnerable) {
                // Creative: the readout and the vignette only.
                return true;
            }
            player.causeFoodExhaustion(0.012F * (amplifier + 1));
        }
        if (amplifier >= 1) {
            int interval = amplifier >= 2 ? 30 : 80;
            if (entity.tickCount % interval == 0) {
                //? if >=1.21.2 {
                /*entity.hurtServer(level, damageSource(level), 1.0F);
                *///?} else {
                entity.hurt(damageSource(entity.level()), 1.0F);
                //?}
            }
        }
        return true;
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return true;
    }

    private static DamageSource damageSource(Level level) {
        //? if >=1.21.2 {
        /*return new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DAMAGE_TYPE));
        *///?} else {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DAMAGE_TYPE));
        //?}
    }
}
