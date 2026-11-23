package dev.atomicbombs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.atomicbombs.block.SundialBlockEntity;
import dev.atomicbombs.platform.ClientPlatform;
import dev.atomicbombs.util.ClientClock;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;

/**
 * Draws Sundial from its anchor: the bomb as one model (every block of the multiblock is invisible), the seconds left
 * lit on its countdown displays, and the rings that turn round the sphere once it is armed, faster and faster, their
 * lamps blinking quicker as the countdown runs out. See {@link SundialModels} for how the models are laid out.
 */
public final class SundialRenderer implements BlockEntityRenderer<SundialBlockEntity> {
    private final BlockRenderDispatcher blocks;

    public SundialRenderer(BlockEntityRendererProvider.Context context) {
        this.blocks = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(SundialBlockEntity entity, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light, int overlay) {
        if (entity.getLevel() == null) {
            return;
        }
        SundialModels.Pose pose = SundialModels.pose(entity, (float) ClientClock.time(entity.getLevel(), partialTick));
        poseStack.pushPose();
        SundialModels.faceAnchor(poseStack, pose);
        poseStack.pushPose();
        SundialModels.placeBomb(poseStack);
        // While Gnomon bursts it the hull is gone, and its fireball lights up what is left.
        int bombLight = pose.bursting() ? LightTexture.FULL_BRIGHT : light;
        renderModel(poseStack, buffers, ClientPlatform.standaloneModel(SundialModels.BOMB), bombLight);
        if (!pose.bursting()) {
            renderModel(poseStack, buffers, ClientPlatform.standaloneModel(SundialModels.HULL), light);
        }
        for (ResourceLocation digit : SundialModels.countdownDigits(pose)) {
            renderModel(poseStack, buffers, ClientPlatform.standaloneModel(digit), LightTexture.FULL_BRIGHT);
        }
        poseStack.popPose();
        // The rings go with the hull.
        if (!pose.bursting()) {
            for (SundialModels.Ring ring : SundialModels.RINGS) {
                poseStack.pushPose();
                SundialModels.placeRing(poseStack, ring, pose);
                renderModel(poseStack, buffers, ClientPlatform.standaloneModel(ring.model()), light);
                if (pose.lampsLit()) {
                    renderModel(poseStack, buffers, ClientPlatform.standaloneModel(ring.litModel()), LightTexture.FULL_BRIGHT);
                }
                poseStack.popPose();
            }
        }
        poseStack.popPose();
    }

    private void renderModel(PoseStack poseStack, MultiBufferSource buffers, BakedModel model, int light) {
        blocks.getModelRenderer().renderModel(poseStack.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()), null, model,
            1.0F, 1.0F, 1.0F, light, OverlayTexture.NO_OVERLAY);
    }

    /** The bomb reaches eight blocks from its anchor, so the game must not drop it when the anchor leaves the view. */
    @Override
    public boolean shouldRenderOffScreen(SundialBlockEntity entity) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return SundialModels.VIEW_DISTANCE;
    }

    // NeoForge culls block entities against this box (no @Override: Fabric has no such method).
    public AABB getRenderBoundingBox(SundialBlockEntity entity) {
        return SundialModels.bounds(entity.getBlockPos());
    }
}
