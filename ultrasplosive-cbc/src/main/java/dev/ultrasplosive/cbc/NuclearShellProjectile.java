package dev.ultrasplosive.cbc;

import dev.ultrasplosive.detonation.NukeDetonation;
import dev.ultrasplosive.detonation.NukeSettings;
import javax.annotation.Nonnull;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonCommonShellProperties;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonFuzePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonProjectilePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.components.EntityDamagePropertiesComponent;

/**
 * The fired nuclear shell. It goes off on whatever it touches first (a block, an entity or the surface of the
 * water) without needing a fuze; a timed or proximity fuze fitted to the shell still works too. Either way it
 * detonates once, as a regular Fat Man.
 */
public class NuclearShellProjectile extends FuzedBigCannonProjectile {
    private boolean detonated;

    public NuclearShellProjectile(EntityType<? extends NuclearShellProjectile> type, Level level) {
        super(type, level);
    }

    @Override
    protected ImpactResult calculateBlockPenetration(ProjectileContext context, BlockState state, BlockHitResult hit) {
        // No bouncing off armour or tunnelling into the hillside: the first block it touches is ground zero.
        detonate(hit.getLocation());
        return new ImpactResult(ImpactResult.KinematicOutcome.STOP, true);
    }

    @Override
    protected boolean onHitEntity(Entity entity, ProjectileContext context) {
        detonate(position());
        return true;
    }

    @Override
    protected boolean onImpactFluid(ProjectileContext context, BlockState state, FluidState fluid, Vec3 impactPos, BlockHitResult hit) {
        // A shot into the sea bursts at the surface, and sends out the tsunami, instead of skipping off it.
        detonate(impactPos);
        return true;
    }

    @Override
    protected void detonate(Position position) {
        // The impact hooks also run on the client, and a fuze may fire on the same tick as an impact.
        if (detonated || !(level() instanceof ServerLevel level)) {
            return;
        }
        detonated = true;
        removeNextTick = true;
        NukeDetonation.detonate(level, new Vec3(position.x(), position.y(), position.z()), NukeSettings.DEFAULT);
    }

    @Override
    public BlockState getRenderedBlockState() {
        return CbcRegistry.NUCLEAR_SHELL.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH);
    }

    private BigCannonCommonShellProperties properties() {
        return CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE.getPropertiesOf(this);
    }

    @Nonnull
    @Override
    protected BigCannonFuzePropertiesComponent getFuzeProperties() {
        return properties().fuze();
    }

    @Nonnull
    @Override
    protected BigCannonProjectilePropertiesComponent getBigCannonProjectileProperties() {
        return properties().bigCannonProperties();
    }

    @Nonnull
    @Override
    public EntityDamagePropertiesComponent getDamageProperties() {
        return properties().damage();
    }

    @Nonnull
    @Override
    protected BallisticPropertiesComponent getBallisticProperties() {
        return properties().ballistics();
    }
}
