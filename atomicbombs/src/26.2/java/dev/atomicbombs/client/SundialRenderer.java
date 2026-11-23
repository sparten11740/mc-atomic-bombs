package dev.atomicbombs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.atomicbombs.block.SundialBlockEntity;
import dev.atomicbombs.platform.ClientPlatform;
import dev.atomicbombs.util.ClientClock;
//? if >=26.1 {
import java.util.ArrayList;
import java.util.List;
//?}
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
//? if >=26.1
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
//? if >=26.1
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
//? if >=26.1
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Draws Sundial from its anchor: the bomb as one model (every block of the multiblock is invisible), the seconds left
 * lit on its countdown displays, and the rings that turn round the sphere once it is armed, faster and faster, their
 * lamps blinking quicker as the countdown runs out. See {@link SundialModels} for how the models are laid out.
 */
public final class SundialRenderer implements BlockEntityRenderer<SundialBlockEntity, SundialRenderer.State> {
    private static final int FULL_BRIGHT = LightCoordsUtil.FULL_BRIGHT;
    //? if >=26.1 {
    /** The models have a single variant; this only satisfies the call that picks one. */
    private final RandomSource random = RandomSource.create();
    //?}

    public SundialRenderer(BlockEntityRendererProvider.Context context) {
    }

    /** What a frame needs to know about the bomb. */
    public static final class State extends BlockEntityRenderState {
        SundialModels.@Nullable Pose pose;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(
        SundialBlockEntity entity, State state, float partialTicks, Vec3 cameraPosition, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress
    ) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partialTicks, cameraPosition, breakProgress);
        state.pose = entity.getLevel() != null ? SundialModels.pose(entity, (float) ClientClock.time(entity.getLevel(), partialTicks)) : null;
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.pose == null) {
            return;
        }
        poseStack.pushPose();
        SundialModels.faceAnchor(poseStack, state.pose);
        poseStack.pushPose();
        SundialModels.placeBomb(poseStack);
        boolean bursting = state.pose.bursting();
        // While Gnomon bursts it the hull is gone, and its fireball lights up what is left.
        submitModel(poseStack, collector, SundialModels.BOMB, bursting ? FULL_BRIGHT : state.lightCoords);
        if (!bursting) {
            submitModel(poseStack, collector, SundialModels.HULL, state.lightCoords);
        }
        for (Identifier digit : SundialModels.countdownDigits(state.pose)) {
            submitModel(poseStack, collector, digit, FULL_BRIGHT);
        }
        poseStack.popPose();
        // The rings go with the hull.
        if (!bursting) {
            boolean lit = state.pose.lampsLit();
            for (SundialModels.Ring ring : SundialModels.RINGS) {
                poseStack.pushPose();
                SundialModels.placeRing(poseStack, ring, state.pose);
                submitModel(poseStack, collector, ring.model(), state.lightCoords);
                if (lit) {
                    submitModel(poseStack, collector, ring.litModel(), FULL_BRIGHT);
                }
                poseStack.popPose();
            }
        }
        poseStack.popPose();
    }

    private void submitModel(PoseStack poseStack, SubmitNodeCollector collector, Identifier id, int light) {
        BlockStateModel model = ClientPlatform.standaloneModel(id);
        if (model == null) {
            return;
        }
        //? if >=26.1 {
        List<BlockStateModelPart> parts = new ArrayList<>();
        model.collectParts(random, parts);
        collector.submitBlockModel(poseStack, Sheets.cutoutBlockItemSheet(), parts, BlockModelRenderState.EMPTY_TINTS,
            light, OverlayTexture.NO_OVERLAY, 0);
        //?} else {
        /*collector.submitBlockModel(poseStack, Sheets.cutoutBlockSheet(), model, 1.0F, 1.0F, 1.0F, light, OverlayTexture.NO_OVERLAY, 0);
        *///?}
    }

    /** The bomb reaches eight blocks from its anchor, so the game must not drop it when the anchor leaves the view. */
    @Override
    public boolean shouldRenderOffScreen() {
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
