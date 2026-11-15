package dev.atomicbombs.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.client.SkyPlumeClient;
import dev.atomicbombs.client.SootSkyClient;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.FogType;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The sky after the blasts. Sundial's soot ({@link SootSkyClient}) is laid over the game's sky as it closes over, and
 * once it covers it completely the game's sky is left out and the soot drawn in its place; the game's clouds fade out
 * under it. Then the blasts' fireballs and clouds are drawn into the sky the way the sun is drawn: textured quads on
 * the sky plane, the glows added onto the sky and the smoke laid over it. The sky writes no depth, so the terrain
 * drawn afterwards stands in front and the cloud rises from behind the hills. Where and how bright comes from
 * {@link SkyPlumeClient}.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererSkyMixin {
    @Unique
    private static final ResourceLocation atomicbombs$FIREBALL =
        ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "textures/environment/celestial/sundial_fireball.png");
    @Unique
    private static final ResourceLocation atomicbombs$PLUME =
        ResourceLocation.fromNamespaceAndPath(AtomicBombs.MOD_ID, "textures/environment/celestial/sundial_plume.png");

    @Shadow
    @Nullable
    private ClientLevel level;

    @Shadow
    private boolean doesMobEffectBlockSky(Camera camera) {
        throw new AssertionError();
    }

    /**
     * Once the soot covers the sky, it is the whole sky: drawn in place of the game's, under the same conditions the
     * game draws its own, with the blasts in it.
     */
    @Inject(method = "renderSky", at = @At("HEAD"), cancellable = true)
    private void atomicbombs$replaceSky(
        Matrix4f frustumMatrix, Matrix4f projectionMatrix, float partialTick, Camera camera, boolean isFoggy, Runnable skyFogSetup, CallbackInfo ci
    ) {
        if (isFoggy || !atomicbombs$normalSky() || !SootSkyClient.hidesSky()) {
            return;
        }
        skyFogSetup.run();
        if (atomicbombs$skyShows(camera)) {
            atomicbombs$renderSootSky(frustumMatrix, partialTick);
        }
        atomicbombs$renderPlumes(frustumMatrix, camera, partialTick);
        ci.cancel();
    }

    /** Every return: the method also leaves early when the dimension draws its own sky. */
    @Inject(method = "renderSky", at = @At("RETURN"))
    private void atomicbombs$overSky(
        Matrix4f frustumMatrix, Matrix4f projectionMatrix, float partialTick, Camera camera, boolean isFoggy, Runnable skyFogSetup, CallbackInfo ci
    ) {
        if (isFoggy) {
            return;
        }
        if (atomicbombs$normalSky() && atomicbombs$skyShows(camera)) {
            atomicbombs$renderSootSky(frustumMatrix, partialTick);
        }
        atomicbombs$renderPlumes(frustumMatrix, camera, partialTick);
    }

    /** The game's clouds fade out as the soot closes over the sky, and are gone once it covers it: it is the cloud now. */
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void atomicbombs$fadeClouds(
        PoseStack poseStack, Matrix4f frustumMatrix, Matrix4f projectionMatrix, float partialTick, double camX, double camY, double camZ, CallbackInfo ci
    ) {
        float cover = SootSkyClient.cover();
        if (cover >= 1.0F) {
            ci.cancel();
        } else if (cover > 0.0F) {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F - cover);
        }
    }

    @Inject(method = "renderClouds", at = @At("RETURN"))
    private void atomicbombs$endCloudFade(
        PoseStack poseStack, Matrix4f frustumMatrix, Matrix4f projectionMatrix, float partialTick, double camX, double camY, double camZ, CallbackInfo ci
    ) {
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** Whether the dimension has the overworld's kind of sky, the one the soot covers. */
    @Unique
    private boolean atomicbombs$normalSky() {
        return level != null && level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL;
    }

    /** Whether the game would draw the sky from where the camera is: not from inside lava or powder snow, nor blinded. */
    @Unique
    private boolean atomicbombs$skyShows(Camera camera) {
        FogType fluid = camera.getFluidInCamera();
        return fluid != FogType.POWDER_SNOW && fluid != FogType.LAVA && !doesMobEffectBlockSky(camera);
    }

    /**
     * The soot sky's layers, each in one draw, coloured to meet the horizon in this frame's fog colour. The sky is
     * drawn before anything else and without depth, so nothing needs sorting.
     */
    @Unique
    private void atomicbombs$renderSootSky(Matrix4f frustumMatrix, float partialTick) {
        float[] fog = RenderSystem.getShaderFogColor();
        if (!SootSkyClient.prepare(partialTick, level.getSunAngle(partialTick), fog[0], fog[1], fog[2])) {
            return;
        }
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        for (SootSkyClient.Layer layer : SootSkyClient.Layer.values()) {
            ResourceLocation texture = layer.texture();
            boolean textured = texture != null;
            atomicbombs$blend(layer.blend());
            if (textured) {
                RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
                RenderSystem.setShaderTexture(0, texture);
            } else {
                // The plain shader, which only throws away pixels with no alpha at all: the textured one would throw
                // away the whole sky while the soot is still fainter than a tenth.
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
            }
            BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,
                textured ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR);
            SootSkyClient.emit(layer, (x, y, z, u, v, red, green, blue, alpha) -> {
                builder.addVertex(frustumMatrix, x, y, z).setColor(red, green, blue, alpha);
                if (textured) {
                    builder.setUv(u, v);
                }
            });
            MeshData mesh = builder.build();
            if (mesh != null) {
                BufferUploader.drawWithShader(mesh);
            }
        }
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
    }

    @Unique
    private static void atomicbombs$blend(SootSkyClient.Blend blend) {
        if (blend == SootSkyClient.Blend.ADD) {
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        } else if (blend == SootSkyClient.Blend.DARKEN) {
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR,
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        } else {
            RenderSystem.defaultBlendFunc();
        }
    }

    @Unique
    private void atomicbombs$renderPlumes(Matrix4f frustumMatrix, Camera camera, float partialTick) {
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
