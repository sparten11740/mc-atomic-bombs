package dev.ultrasplosive.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ultrasplosive.Ultrasplosive;
import dev.ultrasplosive.compat.supplementaries.FlyingNuke;
import dev.ultrasplosive.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * A fired Fat Man drawn as the bomb itself, without the cradle it stands on when placed: the half-size flying model
 * the exporter writes for the regular or creative bomb (whichever was loaded), nose first along its arc and rolling
 * slowly like a fin-stabilised bomb.
 */
public final class FlyingNukeRenderer extends EntityRenderer<FlyingNuke> {
    private static final ModelResourceLocation REGULAR = model("nuke_flying");
    private static final ModelResourceLocation CREATIVE = model("creative_nuke_flying");
    private static final float ROLL_DEGREES_PER_TICK = 3.0F;

    private final BlockRenderDispatcher blocks;

    public FlyingNukeRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.blocks = context.getBlockRenderDispatcher();
        this.shadowRadius = 0.4F;
    }

    private static ModelResourceLocation model(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "block/" + name));
    }

    /** The flying models belong to no block state, so they have to be asked for to be baked. */
    public static void onRegisterModels(ModelEvent.RegisterAdditional event) {
        event.register(REGULAR);
        event.register(CREATIVE);
    }

    @Override
    public void render(FlyingNuke entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light) {
        boolean creative = entity.getItem().is(ModBlocks.CREATIVE_NUKE_ITEM.get());
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(creative ? CREATIVE : REGULAR);
        poseStack.pushPose();
        // Projectiles keep yRot/xRot pointed along their motion: yaw from +z toward +x, pitch positive upward.
        poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTick, entity.yRotO, entity.getYRot())));
        poseStack.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(partialTick, entity.xRotO, entity.getXRot())));
        poseStack.mulPose(Axis.ZP.rotationDegrees((entity.tickCount + partialTick) * ROLL_DEGREES_PER_TICK));
        // The model's nose points toward -z with the bomb's middle at the block's centre: turn the nose to +z and
        // put that middle on the entity.
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
        poseStack.translate(-0.5, -0.5, -0.5);
        blocks.getModelRenderer().renderModel(poseStack.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()), null, model,
            1.0F, 1.0F, 1.0F, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, RenderType.cutout());
        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(FlyingNuke entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
