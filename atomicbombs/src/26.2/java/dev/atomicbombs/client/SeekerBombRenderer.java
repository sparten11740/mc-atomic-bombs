package dev.atomicbombs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.atomicbombs.block.SeekerBlock;
import dev.atomicbombs.entity.SeekerBomb;
import dev.atomicbombs.registry.ModBlocks;
import net.minecraft.client.renderer.SubmitNodeCollector;
//? if >=26.1 {
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
//?}
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws a live seeker as its block model without the cradle (with the drill in burrower mode), turned to its yaw
 * and pitched nose-up or nose-down about its middle, and squashed for a moment when it lands.
 */
public final class SeekerBombRenderer extends EntityRenderer<SeekerBomb, SeekerBombRenderer.State> {
    /** Height of the model's middle above its base, in blocks: what it pitches about. */
    private static final float PIVOT = 0.25F;
    private static final float SQUASH = 0.35F;
    //? if >=26.1 {
    private static final BlockDisplayContext DISPLAY_CONTEXT = BlockDisplayContext.create();

    private final BlockModelResolver blockModels;
    //?}

    public SeekerBombRenderer(EntityRendererProvider.Context context) {
        super(context);
        //? if >=26.1
        this.blockModels = context.getBlockModelResolver();
        this.shadowRadius = 0.3F;
    }

    /** What a frame needs to know about the seeker. */
    public static final class State extends EntityRenderState {
        //? if >=26.1 {
        final BlockModelRenderState block = new BlockModelRenderState();
        //?} else {
        /*BlockState block;
        *///?}
        float squash;
        float yaw;
        float pitch;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(SeekerBomb entity, State state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        BlockState blockState = ModBlocks.NUKE_SEEKER.get().defaultBlockState()
            .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH)
            .setValue(SeekerBlock.MODE, entity.getMode())
            .setValue(SeekerBlock.CRADLE, false);
        //? if >=26.1 {
        blockModels.update(state.block, blockState, DISPLAY_CONTEXT);
        //?} else {
        /*state.block = blockState;
        *///?}
        state.squash = entity.squash(partialTick) * SQUASH;
        state.yaw = Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot());
        state.pitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        // Squash from the ground up, before it is turned, so it always flattens toward the floor.
        poseStack.scale(1.0F + state.squash * 0.5F, 1.0F - state.squash, 1.0F + state.squash * 0.5F);
        poseStack.translate(0.0, PIVOT, 0.0);
        // The model's nose points toward -z; an entity at yaw 0 faces +z. A positive pitch looks down.
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - state.yaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(-state.pitch));
        poseStack.translate(-0.5, -PIVOT, -0.5);
        //? if >=26.1 {
        state.block.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        //?} else {
        /*collector.submitBlock(poseStack, state.block, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        *///?}
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }
}
