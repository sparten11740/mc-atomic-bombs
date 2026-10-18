package dev.ultrasplosive.platform.fabric.mixin;

import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** How readily fire burns a block; Fabric API's flammable block registry feeds into this too. */
@Mixin(FireBlock.class)
public interface FireBlockInvoker {
    @Invoker("getBurnOdds")
    int ultrasplosive$getBurnOdds(BlockState state);
}
