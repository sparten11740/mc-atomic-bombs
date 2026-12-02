package dev.atomicbombs.mixin;

//? if >=26.2
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BlendFunction;
//? if >=26.1
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
//? if <26.3
import com.mojang.blaze3d.pipeline.RenderTarget;
//? if >=26.2 {
import com.mojang.blaze3d.platform.BlendFactor;
//?} else {
/*import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
*///?}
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
//? if <26.1
/*import dev.atomicbombs.AtomicBombsClient;*/
import dev.atomicbombs.client.SkyPlumeClient;
import dev.atomicbombs.client.SootSkyClient;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
//? if >=26.2 && <26.3 {
import java.util.Optional;
//?} else if <26.2 {
/*import java.util.OptionalInt;
*///?}
//? if <26.3
import java.util.OptionalDouble;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
//? if >=26.2
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SkyRenderer;
//? if >=26.3
/*import net.minecraft.client.renderer.state.level.SkyRenderState;*/
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.MoonPhase;
//? if >=26.3
/*import net.minecraft.world.level.dimension.DimensionType;*/
import org.jspecify.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
//? if <26.2
/*import org.joml.Vector3f;*/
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
 *
 * <p>Nothing can be written to the GPU while a render pass is open, not even a draw's transforms, so each frame's soot
 * and blasts are first worked out and written ({@link #atomicbombs$prepareDraws}), and only drawn after. Up to 26.2
 * each part of the sky is drawn in a render pass of its own, and these are drawn in one more after the sun, moon and
 * stars. From 26.3 the game draws the whole sky in one pass: these are prepared before it opens and drawn into it.
 */
@Mixin(SkyRenderer.class)
abstract class SkyRendererMixin {
    @Unique
    private static final Identifier atomicbombs$FIREBALL = AtomicBombs.id("sundial_fireball");
    @Unique
    private static final Identifier atomicbombs$PLUME = AtomicBombs.id("sundial_plume");
    /** The sun's pipeline with ordinary alpha blending in place of its additive one, for the smoke body. */
    @Unique
    private static final RenderPipeline atomicbombs$SMOKE =
        atomicbombs$pipeline("pipeline/sky_smoke", "core/position_tex", DefaultVertexFormat.POSITION_TEX, true, BlendFunction.TRANSLUCENT, true);
    /** The soot sky's own colours, laid over the game's sky by their alpha; as the sunrise, no depth and no culling. */
    @Unique
    private static final RenderPipeline atomicbombs$SOOT_SKY =
        atomicbombs$pipeline("pipeline/soot_sky", "core/position_color", DefaultVertexFormat.POSITION_COLOR, false, BlendFunction.TRANSLUCENT, false);
    /** The soot's textured layers: added on as light, or darkening what is under them by their colour. */
    @Unique
    private static final RenderPipeline atomicbombs$SOOT_LIGHT = atomicbombs$sootLayerPipeline("pipeline/soot_light", BlendFunction.ADDITIVE);
    @Unique
    private static final RenderPipeline atomicbombs$SOOT_SHADE = atomicbombs$sootLayerPipeline("pipeline/soot_shade",
        //? if >=26.2 {
        new BlendFunction(BlendFactor.ZERO, BlendFactor.ONE_MINUS_SRC_COLOR, BlendFactor.ZERO, BlendFactor.ONE));
        //?} else {
        /*new BlendFunction(SourceFactor.ZERO, DestFactor.ONE_MINUS_SRC_COLOR, SourceFactor.ZERO, DestFactor.ONE));
        *///?}
    /** Room for most of a layer's vertices up front; the builders grow if they need more. */
    @Unique
    private static final int atomicbombs$INITIAL_BYTES = 1 << 16;

    @Shadow
    @Final
    private TextureAtlas celestialsAtlas;
    //? if >=26.2 && <26.3 {
    @Shadow
    @Final
    private RenderTarget renderTarget;
    //?}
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
    /** How many of those vertices each layer has this frame, and whether there is any soot to draw. */
    @Unique
    private final int[] atomicbombs$sootVertexCounts = new int[SootSkyClient.Layer.values().length];
    /** This frame's draws, everything they need already written to the GPU, waiting for a render pass. */
    @Unique
    private final List<Consumer<RenderPass>> atomicbombs$draws = new ArrayList<>();
    /** The most vertices one of them draws, and the quad indices fetched for that many before any pass opened. */
    @Unique
    private int atomicbombs$mostVertices;
    @Unique
    private @Nullable GpuBuffer atomicbombs$indices;

    /** Once the soot covers the sky completely, the game's sky dome, sunrise and sunset, sun, moon and stars go. */
    @Inject(method = {"renderSkyDisc", "renderSunriseAndSunset", "renderSun", "renderMoon", "renderStars"}, at = @At("HEAD"), cancellable = true)
    private void atomicbombs$hideSky(CallbackInfo ci) {
        if (SootSkyClient.hidesSky()) {
            ci.cancel();
        }
    }

    //? if >=26.4 {
    /*@Inject(method = "prepare", at = @At("HEAD"))
    private void atomicbombs$prepare(SkyRenderState state, CallbackInfo ci) {
        atomicbombs$prepareDraws(state.sunAngle, state.skybox == DimensionType.Skybox.OVERWORLD);
    }
    *///?} else if >=26.3 {
    /*@Inject(method = "render", at = @At("HEAD"))
    private void atomicbombs$prepare(GpuBufferSlice skyFog, SkyRenderState state, CallbackInfo ci) {
        atomicbombs$prepareDraws(state.sunAngle, state.skybox == DimensionType.Skybox.OVERWORLD);
    }
    *///?}

    //? if >=26.3 {
    /*@Inject(method = "renderSunMoonAndStars", at = @At("TAIL"))
    private void atomicbombs$renderSootAndPlumes(RenderPass pass, PoseStack poseStack, float sunAngle, float moonAngle, float starAngle,
        MoonPhase moonPhase, float rainBrightness, float starBrightness, CallbackInfo ci) {
        atomicbombs$draws.forEach(draw -> draw.accept(pass));
    }
    *///?} else {
    @Inject(method = "renderSunMoonAndStars", at = @At("TAIL"))
    private void atomicbombs$renderSootAndPlumes(PoseStack poseStack, float sunAngle, float moonAngle, float starAngle, MoonPhase moonPhase,
        float rainBrightness, float starBrightness, CallbackInfo ci) {
        atomicbombs$prepareDraws(sunAngle, true);
        if (!atomicbombs$draws.isEmpty()) {
            try (RenderPass pass = atomicbombs$openPass("Soot and blasts in the sky")) {
                atomicbombs$draws.forEach(draw -> draw.accept(pass));
            }
        }
    }

    /** A render pass onto the frame the sky is drawn in, with its depth, keeping what is drawn already. */
    @Unique
    private RenderPass atomicbombs$openPass(String label) {
        //? if >=26.2 {
        RenderTarget target = renderTarget;
        return RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> label,
            target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty());
        //?} else {
        /*RenderTarget target = Minecraft.getInstance().getMainRenderTarget();
        return RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> label,
            target.getColorTextureView(), OptionalInt.empty(), target.getDepthTextureView(), OptionalDouble.empty());
        *///?}
    }
    //?}

    /**
     * Works out this frame's soot (if the sky has room for it) and blasts, writes what they need to the GPU and queues
     * their draws in {@link #atomicbombs$draws}. Only while no render pass is open.
     */
    @Unique
    private void atomicbombs$prepareDraws(float sunAngle, boolean soot) {
        Minecraft minecraft = Minecraft.getInstance();
        float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        atomicbombs$draws.clear();
        atomicbombs$mostVertices = 0;
        atomicbombs$buildQuads();
        if (soot && atomicbombs$uploadSootSky(minecraft, partialTick, sunAngle)) {
            atomicbombs$prepareSootSky();
        }
        for (SkyPlumeClient.Sprite sprite : SkyPlumeClient.sprites(minecraft.gameRenderer.mainCamera().position(), partialTick)) {
            atomicbombs$preparePlume(sprite);
        }
        // The shared quad indices grow (a new buffer, written) when asked for more than they hold: never inside a pass.
        atomicbombs$indices = atomicbombs$mostVertices > 0 ? quadIndices.getBuffer(atomicbombs$mostVertices / 4 * 6) : null;
    }

    /** Queues a draw of this many vertices. */
    @Unique
    private void atomicbombs$queue(int vertexCount, Consumer<RenderPass> draw) {
        atomicbombs$mostVertices = Math.max(atomicbombs$mostVertices, vertexCount);
        atomicbombs$draws.add(draw);
    }

    @Inject(method = "close", at = @At("TAIL"))
    private void atomicbombs$close(CallbackInfo ci) {
        GpuBuffer[] buffers = {atomicbombs$fireballQuad, atomicbombs$plumeQuad, atomicbombs$sootSkyVertices, atomicbombs$sootLayerVertices};
        for (GpuBuffer buffer : buffers) {
            if (buffer != null) {
                buffer.close();
            }
        }
    }

    @Unique
    private static RenderPipeline atomicbombs$sootLayerPipeline(String location, BlendFunction blend) {
        return atomicbombs$pipeline(location, "core/position_tex_color", DefaultVertexFormat.POSITION_TEX_COLOR, true, blend, false);
    }

    /** A pipeline drawing quads into the sky with the shader of that name, sampling Sampler0 if it is textured. */
    @Unique
    private static RenderPipeline atomicbombs$pipeline(String location, String shader, VertexFormat format, boolean textured, BlendFunction blend,
        boolean cull) {
        //? if >=26.3 {
        /*RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS);
        *///?} else if >=26.2 {
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION);
        //?} else {
        /*RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET);
        *///?}
        builder.withLocation(AtomicBombs.id(location))
            .withVertexShader(shader)
            .withFragmentShader(shader);
        if (textured) {
            //? if >=26.2 {
            builder.withBindGroupLayout(BindGroupLayouts.SAMPLER0);
            //?} else {
            /*builder.withSampler("Sampler0");
            *///?}
        }
        if (!cull) {
            builder.withCull(false);
        }
        //? if >=26.2 {
        return builder.withColorTargetState(new ColorTargetState(blend))
            .withVertexBinding(0, format)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .build();
        //?} else if >=26.1 {
        /*return builder.withColorTargetState(new ColorTargetState(blend))
            .withVertexFormat(format, VertexFormat.Mode.QUADS)
            .build();
        *///?} else {
        /*// The sky writes no depth, as the game's own sky pipelines.
        return builder.withBlend(blend)
            .withDepthWrite(false)
            .withVertexFormat(format, VertexFormat.Mode.QUADS)
            .build();
        *///?}
    }

    /** The transforms a draw takes: the model-view matrix, and the colour its shader multiplies by. */
    @Unique
    private static GpuBufferSlice atomicbombs$transforms(Matrix4f modelView, Vector4f color) {
        //? if >=26.2 {
        return RenderSystem.getDynamicUniforms().writeTransform(modelView, color);
        //?} else {
        /*return RenderSystem.getDynamicUniforms().writeTransform(modelView, color, new Vector3f(), new Matrix4f());
        *///?}
    }

    /**
     * Works out the soot sky for this frame, coloured to meet the horizon in this frame's fog colour, and writes its
     * vertices: its own layer into one buffer, its textured layers into another. False if there is no soot to draw.
     */
    @Unique
    private boolean atomicbombs$uploadSootSky(Minecraft minecraft, float partialTick, float sunAngle) {
        //? if >=26.1 {
        Vector4f fog = minecraft.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.fogData.color;
        //?} else {
        /*Vector4f fog = AtomicBombsClient.fogColor();
        *///?}
        if (!SootSkyClient.prepare(partialTick, sunAngle, fog.x(), fog.y(), fog.z())) {
            return false;
        }
        try (ByteBufferBuilder skyBytes = new ByteBufferBuilder(atomicbombs$INITIAL_BYTES);
            ByteBufferBuilder layerBytes = new ByteBufferBuilder(atomicbombs$INITIAL_BYTES)) {
            //? if >=26.2 {
            BufferBuilder sky = new BufferBuilder(skyBytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_COLOR);
            BufferBuilder textured = new BufferBuilder(layerBytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            //?} else {
            /*BufferBuilder sky = new BufferBuilder(skyBytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            BufferBuilder textured = new BufferBuilder(layerBytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            *///?}
            for (SootSkyClient.Layer layer : SootSkyClient.Layer.values()) {
                atomicbombs$sootVertexCounts[layer.ordinal()] = layer.texture() == null
                    ? SootSkyClient.emit(layer, (x, y, z, u, v, red, green, blue, alpha) -> sky.addVertex(x, y, z).setColor(red, green, blue, alpha))
                    : SootSkyClient.emit(layer, (x, y, z, u, v, red, green, blue, alpha) ->
                        textured.addVertex(x, y, z).setUv(u, v).setColor(red, green, blue, alpha));
            }
            atomicbombs$sootSkyVertices = atomicbombs$upload(atomicbombs$sootSkyVertices, "Soot sky vertex buffer", sky);
            atomicbombs$sootLayerVertices = atomicbombs$upload(atomicbombs$sootLayerVertices, "Soot layers vertex buffer", textured);
        }
        return true;
    }

    /** Queues the soot sky written this frame: its own layer from one buffer, its textured layers from the other. */
    @Unique
    private void atomicbombs$prepareSootSky() {
        //? if >=26.2 {
        Matrix4f modelView = RenderSystem.getModelViewMatrixCopy();
        //?} else {
        /*Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix());
        *///?}
        GpuBufferSlice transforms = atomicbombs$transforms(modelView, new Vector4f(1.0F, 1.0F, 1.0F, 1.0F));
        int texturedStart = 0;
        for (SootSkyClient.Layer layer : SootSkyClient.Layer.values()) {
            int count = atomicbombs$sootVertexCounts[layer.ordinal()];
            if (layer.texture() == null) {
                GpuBuffer vertices = atomicbombs$sootSkyVertices;
                atomicbombs$queue(count, pass -> atomicbombs$drawQuads(pass, atomicbombs$SOOT_SKY, transforms, null, vertices, 0, count));
            } else {
                RenderPipeline pipeline = layer.blend() == SootSkyClient.Blend.DARKEN ? atomicbombs$SOOT_SHADE : atomicbombs$SOOT_LIGHT;
                AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(layer.texture());
                GpuBuffer vertices = atomicbombs$sootLayerVertices;
                int first = texturedStart;
                atomicbombs$queue(count, pass -> atomicbombs$drawQuads(pass, pipeline, transforms, texture, vertices, first, count));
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

    /**
     * Draws vertexCount vertices of quads from a buffer, starting at firstVertex, with the transforms and the texture
     * if there is one, indexed by the quad indices fetched for the frame.
     */
    @Unique
    private void atomicbombs$drawQuads(RenderPass pass, RenderPipeline pipeline, GpuBufferSlice transforms, @Nullable AbstractTexture texture,
        @Nullable GpuBuffer vertices, int firstVertex, int vertexCount) {
        GpuBuffer indices = atomicbombs$indices;
        if (vertices == null || vertexCount == 0 || indices == null) {
            return;
        }
        int indexCount = vertexCount / 4 * 6;
        //? if >=26.3 {
        /*pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        *///?} else {
        pass.setPipeline(pipeline);
        //?}
        RenderSystem.bindDefaultUniforms(pass);
        pass.setUniform("DynamicTransforms", transforms);
        if (texture != null) {
            //? if >=26.3 {
            /*pass.setUniform("Sampler0", texture.getTextureView(), texture.getSampler());
            *///?} else {
            pass.bindTexture("Sampler0", texture.getTextureView(), texture.getSampler());
            //?}
        }
        //? if >=26.2 {
        pass.setVertexBuffer(0, vertices.slice());
        pass.setIndexBuffer(indices, quadIndices.type());
        pass.drawIndexed(indexCount, 1, 0, firstVertex, 0);
        //?} else {
        /*pass.setVertexBuffer(0, vertices);
        pass.setIndexBuffer(indices, quadIndices.type());
        pass.drawIndexed(firstVertex, 0, indexCount, 1);
        *///?}
    }

    /** The fireball and plume quads, built once the celestial atlas has the sprites. */
    @Unique
    private void atomicbombs$buildQuads() {
        if (atomicbombs$fireballQuad == null) {
            atomicbombs$fireballQuad = atomicbombs$buildQuad("Blast fireball quad", celestialsAtlas.getSprite(atomicbombs$FIREBALL));
        }
        if (atomicbombs$plumeQuad == null) {
            atomicbombs$plumeQuad = atomicbombs$buildQuad("Blast plume quad", celestialsAtlas.getSprite(atomicbombs$PLUME));
        }
    }

    /** x from -1 to 1, y from 0 (the sprite's bottom edge) to 1, at z -1. */
    @Unique
    private static GpuBuffer atomicbombs$buildQuad(String name, TextureAtlasSprite sprite) {
        VertexFormat format = DefaultVertexFormat.POSITION_TEX;
        try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(8 * format.getVertexSize())) {
            //? if >=26.2 {
            BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.QUADS, format);
            //?} else {
            /*BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, format);
            *///?}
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

    /** Queues one of the blasts in the sky: a fireball added on or a plume laid over, turned onto the sky plane. */
    @Unique
    private void atomicbombs$preparePlume(SkyPlumeClient.Sprite sprite) {
        if (sprite.alpha() <= 0.002F) {
            return;
        }
        GpuBuffer quad = sprite.kind() == SkyPlumeClient.Kind.FIREBALL ? atomicbombs$fireballQuad : atomicbombs$plumeQuad;
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.rotateY(sprite.azimuth());
        modelView.translate(0.0F, sprite.bottom(), 0.0F);
        modelView.scale(sprite.halfWidth(), sprite.top() - sprite.bottom(), SkyPlumeClient.SKY_DISTANCE);
        GpuBufferSlice transforms = atomicbombs$transforms(new Matrix4f(modelView),
            new Vector4f(sprite.red(), sprite.green(), sprite.blue(), sprite.alpha()));
        modelView.popMatrix();
        RenderPipeline pipeline = sprite.additive() ? RenderPipelines.CELESTIAL : atomicbombs$SMOKE;
        atomicbombs$queue(8, pass -> atomicbombs$drawQuads(pass, pipeline, transforms, celestialsAtlas, quad, 0, 8));
    }
}
