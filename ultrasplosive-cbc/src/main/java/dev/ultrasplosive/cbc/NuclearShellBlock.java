package dev.ultrasplosive.cbc;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.DirectionalBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.SimpleShellBlock;

/** A big cannon shell with a Fat Man inside. Loaded, rammed and fuzed like CBC's HE shell. */
public class NuclearShellBlock extends SimpleShellBlock<NuclearShellProjectile> {
    private static final MapCodec<NuclearShellBlock> CODEC = simpleCodec(NuclearShellBlock::new);

    public NuclearShellBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    public boolean isBaseFuze() {
        return false;
    }

    @Override
    public EntityType<? extends NuclearShellProjectile> getAssociatedEntityType() {
        return CbcRegistry.NUCLEAR_SHELL_PROJECTILE.get();
    }
}
