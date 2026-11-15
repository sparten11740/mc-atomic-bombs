package dev.atomicbombs.mixin;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.BlendFactor;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.atomicbombs.AtomicBombs;
import dev.atomicbombs.client.SkyPlumeClient;
import dev.atomicbombs.client.SootSkyClient;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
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
 * The sky after the blasts. After the sun, moon and stars, Sundial's soot ({@link SootSkyClient}) is laid over the
 * sky as it closes over; once it covers it completely the game's sky dome, sunrise, sun, moon and stars are left out
 * and only the soot drawn. Then the blasts' fireballs and clouds are drawn into the sky the way the sun is drawn:
 * sprites from the celestial atlas on the sky plane, the glows added onto the sky and the smoke laid over it. Terrain
 * drawn later stands in front of them, so the cloud rises from behind the hills. Where and how bright comes from
 * {@link SkyPlumeClient}. (The game's clouds fade out under the soot through the cloud colour attribute, in
 * NuclearWinterAttributes.)
 */
@Mixin(SkyRenderer.class)
abstract class SkyRendererMixin {
    @Unique
    private static final Identifier atomicbombs$FIREBALL = Identifier.fromNamespaceAndPath(AtomicBombs.MOD_ID, "sundial_fireball");
    @Unique
    private static final Identifier atomicbombs$PLUME = Identifier.fromNamespaceAndPath(AtomicBombs.MOD_ID, "sundial_plume");
    /** The sun's pipeline with ordinary alpha blending in place of its additive one, for the smoke body. */
    @Unique
    private static final RenderPipeline atomicbombs$SMOKE = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
        .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
        .withLocation(Identifier.fromNamespaceAndPath(AtomicBombs.MOD_ID, "pipeline/sky_smoke"))
        .withVertexShader("core/position_tex")
        .withFragmentShader("core/position_tex")
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .build();
    /** The soot sky's own colours, laid over the game's sky by their alpha; like the sunrise, no depth and no culling. */
    @Unique
    private static final RenderPipeline atomicbombs$SOOT_SKY = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
        .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
        .withLocation(Identifier.fromNamespaceAndPath(AtomicBombs.MOD_ID, "pipeline/soot_sky"))
        .withVertexShader("core/position_color")
        .withFragmentShader("core/position_color")
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withCull(false)
        .build();
    /** The soot's textured layers: added on as light, or darkening what is under them by their colour. */
    @Unique
    private static final RenderPipeline atomicbombs$SOOT_LIGHT = atomicbombs$sootLayerPipeline("pipeline/soot_light", BlendFunction.ADDITIVE);
    @Unique
    private static final RenderPipeline atomicbombs$SOOT_SHADE = atomicbombs$sootLayerPipeline("pipeline/soot_shade",
        new BlendFunction(BlendFactor.ZERO, BlendFactor.ONE_MINUS_SRC_COLOR, BlendFactor.ZERO, BlendFactor.ONE));
    /** Room for most of a layer's vertices up front; the builders grow if they need more. */
    @Unique
    private static final int atomicbombs$INITIAL_BYTES = 1 << 16;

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
    private @Nullable GpuBuffer atomicbombs$fireballQuad;
    @Unique
    private @Nullable GpuBuffer atomicbombs$plumeQuad;
    /** The soot sky's vertices, written anew every frame: its own layer, and its textured layers one after another. */
    @Unique
    private @Nullable GpuBuffer atomicbombs$sootSkyVertices;
    @Unique
    private @Nullable GpuBuffer atomicbombs$sootLayerVertices;

    /** Once the soot covers the sky completely, the game's sky dome, sunrise and sunset, sun, moon and stars are left out. */
    @Inject(method = {"renderSkyDisc", "renderSunriseAndSunset", "renderSun", "renderMoon", "renderStars"}, at = @At("HEAD"), cancellable = true)
    private void atomicbombs$hideSky(CallbackInfo ci) {
        if (SootSkyClient.hidesSky()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderSunMoonAndStars", at = @At("TAIL"))
    private void atomicbombs$renderSootAndPlumes(PoseStack poseStack, float sunAngle, float moonAngle, float starAngle, MoonPhase moonPhase,
        float rainBrightness, float starBrightness, CallbackInfo ci) {
        Minecraft minecraft = Minecraft.getInstance();
        float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        atomicbombs$renderSootSky(minecraft, partialTick, sunAngle);
        List<SkyPlumeClient.Sprite> sprites = SkyPlumeClient.sprites(minecraft.gameRenderer.mainCamera().position(), partialTick);
        for (SkyPlumeClient.Sprite sprite : sprites) {
            if (sprite.kind() == SkyPlumeClient.Kind.FIREBALL) {
                if (atomicbombs$fireballQuad == null) {
                    atomicbombs$fireballQuad = atomicbombs$buildQuad("Blast fireball quad", celestialsAtlas.getSprite(atomicbombs$FIREBALL));
                }
                atomicbombs$draw(atomicbombs$fireballQuad, sprite);
            } else {
                if (atomicbombs$plumeQuad == null) {
                    atomicbombs$plumeQuad = atomicbombs$buildQuad("Blast plume quad", celestialsAtlas.getSprite(atomicbombs$PLUME));
                }
                atomicbombs$draw(atomicbombs$plumeQuad, sprite);
            }
        }
    }

    @Inject(method = "close", at = @At("TAIL"))
    private void atomicbombs$close(CallbackInfo ci) {
        for (GpuBuffer buffer : new GpuBuffer[] {atomicbombs$fireballQuad, atomicbombs$plumeQuad, atomicbombs$sootSkyVertices, atomicbombs$sootLayerVertices}) {
            if (buffer != null) {
                buffer.close();
            }
        }
    }

    @Unique
    private static RenderPipeline atomicbombs$sootLayerPipeline(String location, BlendFunction blend) {
        return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
            .withLocation(Identifier.fromNamespaceAndPath(AtomicBombs.MOD_ID, location))
            .withVertexShader("core/position_tex_color")
            .withFragmentShader("core/position_tex_color")
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withColorTargetState(new ColorTargetState(blend))
            .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withCull(false)
            .build();
    }

    /**
     * The soot sky, coloured to meet the horizon in this frame's fog colour: its own layer from one buffer, then its
     * textured layers from another, each drawn from where it starts in it.
     */
    @Unique
    private void atomicbombs$renderSootSky(Minecraft minecraft, float partialTick, float sunAngle) {
        Vector4f fog = minecraft.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.fogData.color;
        if (!SootSkyClient.prepare(partialTick, sunAngle, fog.x(), fog.y(), fog.z())) {
            return;
        }
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy());
        SootSkyClient.Layer[] layers = SootSkyClient.Layer.values();
        int[] vertexCounts = new int[layers.length];
        try (ByteBufferBuilder skyBytes = new ByteBufferBuilder(atomicbombs$INITIAL_BYTES);
            ByteBufferBuilder layerBytes = new ByteBufferBuilder(atomicbombs$INITIAL_BYTES)) {
            BufferBuilder sky = new BufferBuilder(skyBytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_COLOR);
            BufferBuilder textured = new BufferBuilder(layerBytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (SootSkyClient.Layer layer : layers) {
                vertexCounts[layer.ordinal()] = layer.texture() == null
                    ? SootSkyClient.emit(layer, (x, y, z, u, v, red, green, blue, alpha) -> sky.addVertex(x, y, z).setColor(red, green, blue, alpha))
                    : SootSkyClient.emit(layer, (x, y, z, u, v, red, green, blue, alpha) ->
                        textured.addVertex(x, y, z).setUv(u, v).setColor(red, green, blue, alpha));
            }
            atomicbombs$sootSkyVertices = atomicbombs$upload(atomicbombs$sootSkyVertices, "Soot sky vertex buffer", sky);
            atomicbombs$sootLayerVertices = atomicbombs$upload(atomicbombs$sootLayerVertices, "Soot layers vertex buffer", textured);
        }
        int texturedStart = 0;
        for (SootSkyClient.Layer layer : layers) {
            int count = vertexCounts[layer.ordinal()];
            if (layer.texture() == null) {
                atomicbombs$drawSoot(atomicbombs$SOOT_SKY, atomicbombs$sootSkyVertices, transforms, null, 0, count);
            } else {
                RenderPipeline pipeline = layer.blend() == SootSkyClient.Blend.DARKEN ? atomicbombs$SOOT_SHADE : atomicbombs$SOOT_LIGHT;
                atomicbombs$drawSoot(pipeline, atomicbombs$sootLayerVertices, transforms, layer.texture(), texturedStart, count);
                texturedStart += count;
            }
        }
    }

    /**
     * Writes what a builder holds into a vertex buffer, replacing the buffer with a bigger one first if it is too
     * small, and returns the buffer to draw from; an empty builder leaves the buffer as it is.
     */
    @Unique
    private static @Nullable GpuBuffer atomicbombs$upload(@Nullable GpuBuffer buffer, String name, BufferBuilder builder) {
        try (MeshData mesh = builder.build()) {
            if (mesh == null) {
                return buffer;
            }
            ByteBuffer data = mesh.vertexBuffer();
            GpuDevice device = RenderSystem.getDevice();
            if (buffer == null || buffer.size() < data.remaining()) {
                if (buffer != null) {
                    buffer.close();
                }
                buffer = device.createBuffer(() -> name, GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, data.remaining());
            }
            device.createCommandEncoder().writeToBuffer(buffer.slice(), data);
            return buffer;
        }
    }

    /** Draws vertexCount vertices of quads from a buffer, starting at firstVertex, with the texture if there is one. */
    @Unique
    private void atomicbombs$drawSoot(RenderPipeline pipeline, @Nullable GpuBuffer vertices, GpuBufferSlice transforms, @Nullable Identifier texture,
        int firstVertex, int vertexCount) {
        if (vertices == null || vertexCount == 0) {
            return;
        }
        int indexCount = vertexCount / 4 * 6;
        GpuBuffer indices = quadIndices.getBuffer(indexCount);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Soot sky",
            renderTarget.getColorTextureView(), Optional.empty(), renderTarget.getDepthTextureView(), OptionalDouble.empty())) {
            pass.setPipeline(pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", transforms);
            if (texture != null) {
                AbstractTexture sampled = Minecraft.getInstance().getTextureManager().getTexture(texture);
                pass.bindTexture("Sampler0", sampled.getTextureView(), sampled.getSampler());
            }
            pass.setVertexBuffer(0, vertices.slice());
            pass.setIndexBuffer(indices, quadIndices.type());
            pass.drawIndexed(indexCount, 1, 0, firstVertex, 0);
        }
    }

    /** x from -1 to 1, y from 0 (the sprite's bottom edge) to 1, at z -1. */
    @Unique
    private static GpuBuffer atomicbombs$buildQuad(String name, TextureAtlasSprite sprite) {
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
    private void atomicbombs$draw(GpuBuffer quad, SkyPlumeClient.Sprite sprite) {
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
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Blast in the sky",
            renderTarget.getColorTextureView(), Optional.empty(), renderTarget.getDepthTextureView(), OptionalDouble.empty())) {
            pass.setPipeline(sprite.additive() ? RenderPipelines.CELESTIAL : atomicbombs$SMOKE);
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
