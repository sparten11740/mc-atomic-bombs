package dev.ultrasplosive.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ultrasplosive.block.NukeBlock;
import dev.ultrasplosive.compat.supplementaries.FlyingNuke;
import dev.ultrasplosive.registry.ModBlocks;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A fired Fat Man drawn as the real bomb: the sixteen part models of the placed assembly (regular or creative,
 * whichever was loaded), shrunk to half size, nose first along its arc and rolling slowly like a fin-stabilised
 * bomb.
 */
public final class FlyingNukeRenderer extends EntityRenderer<FlyingNuke> {
    /** Half size: about two blocks long, so it does not dwarf the cannon that fired it. */
    private static final float SCALE = 0.5F;
    private static final float ROLL_DEGREES_PER_TICK = 3.0F;

    /** One part of the assembly: where it sits relative to the anchor block, and the state that draws it. */
    private record PartModel(BlockPos offset, BlockState state) {
    }

    private final BlockRenderDispatcher blocks;
    private final List<PartModel> regular;
    private final List<PartModel> creative;

    public FlyingNukeRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.blocks = context.getBlockRenderDispatcher();
        this.shadowRadius = 0.4F;
        this.regular = partModels(ModBlocks.NUKE.get());
        this.creative = partModels(ModBlocks.CREATIVE_NUKE.get());
    }

    /** The assembly laid out facing north (nose toward -z), as it would be placed. */
    private static List<PartModel> partModels(NukeBlock block) {
        BlockState base = block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH);
        return NukeBlock.Part.ALL.stream()
            .map(part -> new PartModel(part.at(BlockPos.ZERO, Direction.NORTH), part.applyTo(base)))
            .toList();
    }

    @Override
    public void render(FlyingNuke entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light) {
        List<PartModel> parts = entity.getItem().is(ModBlocks.CREATIVE_NUKE_ITEM.get()) ? creative : regular;
        poseStack.pushPose();
        // Projectiles keep yRot/xRot pointed along their motion: yaw from +z toward +x, pitch positive upward.
        poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTick, entity.yRotO, entity.getYRot())));
        poseStack.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(partialTick, entity.xRotO, entity.getXRot())));
        poseStack.mulPose(Axis.ZP.rotationDegrees((entity.tickCount + partialTick) * ROLL_DEGREES_PER_TICK));
        poseStack.scale(SCALE, SCALE, SCALE);
        // The north-facing assembly spans x 0..2, y 0..2, z -3..1 from its anchor block: turn the nose to +z and
        // put the assembly's middle on the entity.
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
        poseStack.translate(-1.0, -1.0, 1.0);
        for (PartModel part : parts) {
            poseStack.pushPose();
            poseStack.translate(part.offset().getX(), part.offset().getY(), part.offset().getZ());
            blocks.renderSingleBlock(part.state(), poseStack, buffers, light, OverlayTexture.NO_OVERLAY);
            poseStack.popPose();
        }
        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(FlyingNuke entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
