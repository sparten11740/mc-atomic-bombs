package dev.ultrasplosive.mixin;

import com.mojang.datafixers.util.Either;
import dev.ultrasplosive.detonation.NuclearWinter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * In Sundial's nuclear winter no bed skips the night: there is no tomorrow to wake up to. A bed the player could
 * have slept in still sets the spawn point; one too far away or blocked is left to the game to refuse as usual.
 * (26.x does this through the winter's bed rule attribute instead.)
 */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
    @Shadow
    private boolean bedInRange(BlockPos pos, Direction direction) {
        throw new AssertionError();
    }

    @Shadow
    private boolean bedBlocked(BlockPos pos, Direction direction) {
        throw new AssertionError();
    }

    @Inject(method = "startSleepInBed", at = @At("HEAD"), cancellable = true)
    private void ultrasplosive$noTomorrow(BlockPos at, CallbackInfoReturnable<Either<Player.BedSleepingProblem, Unit>> cir) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (NuclearWinter.strength(player.level()) <= 0.5F || !player.level().dimensionType().natural() || player.isSleeping()) {
            return;
        }
        BlockState bed = player.level().getBlockState(at);
        if (!bed.hasProperty(HorizontalDirectionalBlock.FACING)) {
            return;
        }
        Direction facing = bed.getValue(HorizontalDirectionalBlock.FACING);
        if (!bedInRange(at, facing) || bedBlocked(at, facing)) {
            return;
        }
        player.setRespawnPosition(player.level().dimension(), at, player.getYRot(), false, true);
        // OTHER_PROBLEM carries no message of its own, so the game's "sleep only at night" does not contradict this.
        player.displayClientMessage(Component.translatable("ultrasplosive.no_tomorrow"), true);
        cir.setReturnValue(Either.left(Player.BedSleepingProblem.OTHER_PROBLEM));
    }
}
