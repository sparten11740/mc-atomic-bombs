package dev.atomicbombs.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.client.SkyPlumeClient;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the blasts' fireballs and clouds into the sky once the sun, moon and stars are there, the way the sun is
 * drawn: textured quads on the sky plane, the glows added onto the sky and the smoke laid over it. The sky writes no
 * depth, so the terrain drawn afterwards stands in front and the cloud rises from behind the hills. Where and how
 * bright comes from {@link SkyPlumeClient}.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererSkyMixin {
    @Unique
    private static final ResourceLocation atomicbombs$FIREBALL =
        ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "textures/environment/celestial/sundial_fireball.png");
    @Unique
    private static final ResourceLocation atomicbombs$PLUME =
        ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "textures/environment/celestial/sundial_plume.png");

    /** Every return: the method also leaves early when the dimension draws its own sky. */
    @Inject(method = "renderSky", at = @At("RETURN"))
    private void atomicbombs$renderPlumes(
        Matrix4f frustumMatrix, Matrix4f projectionMatrix, float partialTick, Camera camera, boolean isFoggy, Runnable skyFogSetup, CallbackInfo ci
    ) {
        if (isFoggy) {
            return;
        }
        List<SkyPlumeClient.Sprite> sprites = SkyPlumeClient.sprites(camera.getPosition(), partialTick);
        if (sprites.isEmpty()) {
            return;
        }
        PoseStack poseStack = new PoseStack();
        poseStack.mulPose(frustumMatrix);
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        for (SkyPlumeClient.Sprite sprite : sprites) {
            if (sprite.alpha() <= 0.002F) {
                continue;
            }
            if (sprite.additive()) {
                RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
            } else {
                RenderSystem.defaultBlendFunc();
            }
            RenderSystem.setShaderColor(sprite.red(), sprite.green(), sprite.blue(), sprite.alpha());
            RenderSystem.setShaderTexture(0, sprite.kind() == SkyPlumeClient.Kind.FIREBALL ? atomicbombs$FIREBALL : atomicbombs$PLUME);
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotation(sprite.azimuth()));
            Matrix4f pose = poseStack.last().pose();
            float z = -SkyPlumeClient.SKY_DISTANCE;
            BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            builder.addVertex(pose, -sprite.halfWidth(), sprite.bottom(), z).setUv(0.0F, 1.0F);
            builder.addVertex(pose, sprite.halfWidth(), sprite.bottom(), z).setUv(1.0F, 1.0F);
            builder.addVertex(pose, sprite.halfWidth(), sprite.top(), z).setUv(1.0F, 0.0F);
            builder.addVertex(pose, -sprite.halfWidth(), sprite.top(), z).setUv(0.0F, 0.0F);
            BufferUploader.drawWithShader(builder.buildOrThrow());
            poseStack.popPose();
        }
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
    }
}
