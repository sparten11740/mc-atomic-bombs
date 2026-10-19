package dev.ultrasplosive.mixin;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.ultrasplosive.Ultrasplosive;
import dev.ultrasplosive.client.SkyPlumeClient;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.MoonPhase;
import org.jspecify.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws Sundial's fireball and plume into the sky after the sun, moon and stars, the way the sun is drawn: a glowing
 * sprite from the celestial atlas, added onto the sky. Terrain drawn later stands in front of it, so the cloud rises
 * from behind the hills. Where and how bright comes from {@link SkyPlumeClient}.
 */
@Mixin(SkyRenderer.class)
abstract class SkyRendererMixin {
    @Unique
    private static final Identifier ultrasplosive$FIREBALL = Identifier.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "sundial_fireball");
    @Unique
    private static final Identifier ultrasplosive$PLUME = Identifier.fromNamespaceAndPath(Ultrasplosive.MOD_ID, "sundial_plume");

    @Shadow
    @Final
    private TextureAtlas celestialsAtlas;
    @Shadow
    @Final
    private RenderTarget renderTarget;
    @Shadow
    @Final
    private RenderSystem.AutoStorageIndexBuffer quadIndices;

    /** Unit quads facing the camera along -z, both windings so no face culling hides them: built on first use. */
    @Unique
    private @Nullable GpuBuffer ultrasplosive$fireballQuad;
    @Unique
    private @Nullable GpuBuffer ultrasplosive$plumeQuad;

    @Inject(method = "renderSunMoonAndStars", at = @At("TAIL"))
    private void ultrasplosive$renderSundial(PoseStack poseStack, float sunAngle, float moonAngle, float starAngle, MoonPhase moonPhase,
        float rainBrightness, float starBrightness, CallbackInfo ci) {
        Minecraft minecraft = Minecraft.getInstance();
        List<SkyPlumeClient.Frame> frames = SkyPlumeClient.frames(minecraft.gameRenderer.mainCamera().position(),
            minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
        for (SkyPlumeClient.Frame frame : frames) {
            if (frame.plume() != null) {
                if (ultrasplosive$plumeQuad == null) {
                    ultrasplosive$plumeQuad = ultrasplosive$buildQuad("Sundial plume quad", celestialsAtlas.getSprite(ultrasplosive$PLUME));
                }
                ultrasplosive$draw(ultrasplosive$plumeQuad, frame.plume());
            }
            if (frame.fireball() != null) {
                if (ultrasplosive$fireballQuad == null) {
                    ultrasplosive$fireballQuad = ultrasplosive$buildQuad("Sundial fireball quad", celestialsAtlas.getSprite(ultrasplosive$FIREBALL));
                }
                ultrasplosive$draw(ultrasplosive$fireballQuad, frame.fireball());
            }
        }
    }

    @Inject(method = "close", at = @At("TAIL"))
    private void ultrasplosive$close(CallbackInfo ci) {
        if (ultrasplosive$fireballQuad != null) {
            ultrasplosive$fireballQuad.close();
        }
        if (ultrasplosive$plumeQuad != null) {
            ultrasplosive$plumeQuad.close();
        }
    }

    /** x from -1 to 1, y from 0 (the sprite's bottom edge) to 1, at z -1. */
    @Unique
    private static GpuBuffer ultrasplosive$buildQuad(String name, TextureAtlasSprite sprite) {
        VertexFormat format = DefaultVertexFormat.POSITION_TEX;
        try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(8 * format.getVertexSize())) {
            BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.QUADS, format);
            builder.addVertex(-1.0F, 0.0F, -1.0F).setUv(sprite.getU0(), sprite.getV1());
            builder.addVertex(1.0F, 0.0F, -1.0F).setUv(sprite.getU1(), sprite.getV1());
            builder.addVertex(1.0F, 1.0F, -1.0F).setUv(sprite.getU1(), sprite.getV0());
            builder.addVertex(-1.0F, 1.0F, -1.0F).setUv(sprite.getU0(), sprite.getV0());
            builder.addVertex(-1.0F, 1.0F, -1.0F).setUv(sprite.getU0(), sprite.getV0());
            builder.addVertex(1.0F, 1.0F, -1.0F).setUv(sprite.getU1(), sprite.getV0());
            builder.addVertex(1.0F, 0.0F, -1.0F).setUv(sprite.getU1(), sprite.getV1());
            builder.addVertex(-1.0F, 0.0F, -1.0F).setUv(sprite.getU0(), sprite.getV1());
            try (MeshData mesh = builder.buildOrThrow()) {
                return RenderSystem.getDevice().createBuffer(() -> name, GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
            }
        }
    }

    @Unique
    private void ultrasplosive$draw(GpuBuffer quad, SkyPlumeClient.Sprite sprite) {
        if (sprite.alpha() <= 0.002F) {
            return;
        }
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.rotateY(sprite.azimuth());
        modelView.translate(0.0F, sprite.bottom(), 0.0F);
        modelView.scale(sprite.halfWidth(), sprite.top() - sprite.bottom(), SkyPlumeClient.SKY_DISTANCE);
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(modelView),
            new Vector4f(sprite.red(), sprite.green(), sprite.blue(), sprite.alpha()));
        GpuBuffer indices = quadIndices.getBuffer(12);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Sundial in the sky",
            renderTarget.getColorTextureView(), Optional.empty(), renderTarget.getDepthTextureView(), OptionalDouble.empty())) {
            pass.setPipeline(RenderPipelines.CELESTIAL);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", transforms);
            pass.bindTexture("Sampler0", celestialsAtlas.getTextureView(), celestialsAtlas.getSampler());
            pass.setVertexBuffer(0, quad.slice());
            pass.setIndexBuffer(indices, quadIndices.type());
            pass.drawIndexed(12, 1, 0, 0, 0);
        }
        modelView.popMatrix();
    }
}
