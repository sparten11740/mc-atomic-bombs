package dev.atomicbombs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.compat.supplementaries.FlyingNuke;
import dev.atomicbombs.platform.ClientPlatform;
import dev.atomicbombs.registry.ModBlocks;
//? if >=26.1
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
//? if >=26.1
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
//? if >=26.1
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
//? if >=26.1
import net.minecraft.util.RandomSource;

/**
 * A fired Fat Man drawn as the bomb itself, without the cradle it stands on when placed: the half-size flying model
 * the exporter writes for the regular or creative bomb (whichever was loaded), nose first along its arc and rolling
 * slowly like a fin-stabilised bomb.
 */
public final class FlyingNukeRenderer extends EntityRenderer<FlyingNuke, FlyingNukeRenderer.State> {
    private static final Identifier REGULAR = model("nuke_flying");
    private static final Identifier CREATIVE = model("creative_nuke_flying");
    /** The flying models belong to no block state, so the loader has to be asked to bake them. */
    public static final List<Identifier> MODELS = List.of(REGULAR, CREATIVE);
    private static final float ROLL_DEGREES_PER_TICK = 3.0F;

    //? if >=26.1 {
    /** The model has a single variant; this only satisfies the call that picks one. */
    private final RandomSource random = RandomSource.create();
    private final List<BlockStateModelPart> parts = new ArrayList<>();
    //?}

    public FlyingNukeRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.4F;
    }

    private static Identifier model(String name) {
        return Identifier.fromNamespaceAndPath(AtomicBombs.MOD_ID, "block/" + name);
    }

    /** What a frame needs to know about the bomb. */
    public static final class State extends EntityRenderState {
        boolean creative;
        float yaw;
        float pitch;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(FlyingNuke entity, State state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        state.creative = entity.getItem().is(ModBlocks.CREATIVE_NUKE_ITEM.get());
        // Projectiles keep yRot/xRot pointed along their motion: yaw from +z toward +x, pitch positive upward.
        state.yaw = Mth.lerp(partialTick, entity.yRotO, entity.getYRot());
        state.pitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        BlockStateModel model = ClientPlatform.standaloneModel(state.creative ? CREATIVE : REGULAR);
        if (model != null) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(state.yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(-state.pitch));
            poseStack.mulPose(Axis.ZP.rotationDegrees(state.ageInTicks * ROLL_DEGREES_PER_TICK));
            // The model's nose points toward -z with the bomb's middle at the block's centre: turn the nose to +z and
            // put that middle on the entity.
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
            poseStack.translate(-0.5, -0.5, -0.5);
            //? if >=26.1 {
            parts.clear();
            model.collectParts(random, parts);
            collector.submitBlockModel(poseStack, Sheets.cutoutBlockItemSheet(), List.copyOf(parts), BlockModelRenderState.EMPTY_TINTS,
                state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
            //?} else {
            /*collector.submitBlockModel(poseStack, Sheets.cutoutBlockSheet(), model, 1.0F, 1.0F, 1.0F, state.lightCoords, OverlayTexture.NO_OVERLAY,
                state.outlineColor);
            *///?}
            poseStack.popPose();
        }
        super.submit(state, poseStack, collector, camera);
    }
}
