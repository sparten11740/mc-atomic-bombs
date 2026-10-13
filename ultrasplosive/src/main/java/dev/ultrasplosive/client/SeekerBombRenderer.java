package dev.ultrasplosive.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ultrasplosive.block.SeekerBlock;
import dev.ultrasplosive.entity.SeekerBomb;
import dev.ultrasplosive.registry.ModBlocks;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws a live seeker as its block model without the cradle (with the drill in burrower mode), turned to its yaw
 * and pitched nose-up or nose-down about its middle, and squashed for a moment when it lands.
 */
public final class SeekerBombRenderer extends EntityRenderer<SeekerBomb> {
    /** Height of the model's middle above its base, in blocks: what it pitches about. */
    private static final float PIVOT = 0.25F;
    private static final float SQUASH = 0.35F;

    private final BlockRenderDispatcher blocks;

    public SeekerBombRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.blocks = context.getBlockRenderDispatcher();
        this.shadowRadius = 0.3F;
    }

    @Override
    public void render(SeekerBomb entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light) {
        BlockState state = ModBlocks.NUKE_SEEKER.get().defaultBlockState()
            .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH)
            .setValue(SeekerBlock.MODE, entity.getMode())
            .setValue(SeekerBlock.CRADLE, false);
        float squash = entity.squash(partialTick) * SQUASH;
        poseStack.pushPose();
        // Squash from the ground up, before it is turned, so it always flattens toward the floor.
        poseStack.scale(1.0F + squash * 0.5F, 1.0F - squash, 1.0F + squash * 0.5F);
        poseStack.translate(0.0, PIVOT, 0.0);
        // The model's nose points toward -z; an entity at yaw 0 faces +z. A positive pitch looks down.
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot())));
        poseStack.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(partialTick, entity.xRotO, entity.getXRot())));
        poseStack.translate(-0.5, -PIVOT, -0.5);
        blocks.renderSingleBlock(state, poseStack, buffers, light, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(SeekerBomb entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
