plugins {
    id("dev.kikugie.stonecutter")
}

// The node the IDE shows and runs; switch with the "Set active project to ..." tasks. Only a 1.21.1 or 26.2 node can be
// active (see version-sources.gradle.kts).
stonecutter active "1.21.1-neoforge"

stonecutter parameters {
    // `//? if fabric` and `//? if neoforge` in the sources, from the loader half of the node's name.
    constants.match(current.project.substringAfterLast('-'), "fabric", "neoforge")
    // `//? if supplementaries` around the code that needs that mod, on the versions it has a release for: those whose
    // gradle.properties set supplementaries=true. The build scripts read the same property for its dependencies.
    constants["supplementaries"] = project.findProperty("supplementaries") == "true"

    // Plain renames, swapped in for the versions that have them; src/main and src/1.21.1 keep the names of the version
    // they are checked in for (vcsVersion in settings.gradle.kts), src/26.2 those of 26.2. Rules run over all of them
    // and switching the active version swaps them back, so each new text must not appear in code both versions share.
    // Changes beyond a rename go in `//? if` blocks instead.
    fun rename(since: String, from: String, to: String) =
        replacements.string(current.parsed >= since) { replace(from, to) }
    // The same for a name that only some versions use, from `since` up to but not including `until`.
    fun rename(since: String, until: String, from: String, to: String) =
        replacements.string(current.parsed >= since && current.parsed < until) { replace(from, to) }
    rename("1.21.2", ".setUnsaved(true)", ".markUnsaved()")
    rename("1.21.2", ".isSolidRender(level, pos)", ".isSolidRender()")
    rename("1.21.2", "living.hurt(level.damageSources()", "living.hurtServer(level, level.damageSources()")
    rename("1.21.2", "level.onBlockStateChange(", "level.updatePOIOnBlockStateChange(")
    rename("1.21.2", ".getTimer().getGameTimeDeltaPartialTick(", ".getDeltaTracker().getGameTimeDeltaPartialTick(")
    // Only Entity's moveTo became snapTo; PathNavigation's (SundialPanic) kept its name, so these name the callers.
    rename("1.21.5", "bomb.moveTo(", "bomb.snapTo(")
    rename("1.21.5", "level.getForcedChunks()", "level.getForceLoadedChunks()")
    rename("1.21.5", "bolt.moveTo(", "bolt.snapTo(")
    rename("1.21.11", "ResourceLocation", "Identifier")
    rename("1.21.11", "player.canInteractWithBlock(", "player.isWithinBlockInteractionRange(")
    rename("1.21.11", "world.entity.vehicle.MinecartTNT", "world.entity.vehicle.minecart.MinecartTNT")
    rename("1.21.11", "projectile.ThrowableItemProjectile", "projectile.throwableitemprojectile.ThrowableItemProjectile")
    rename("1.21.11", "world.entity.monster.Skeleton;", "world.entity.monster.skeleton.Skeleton;")
    rename("26.1", "renderer.block.model.BlockStateModel;", "renderer.block.dispatch.BlockStateModel;")
    // 26.1 moved the level's render states into a package of their own.
    rename("26.1", "renderer.state.CameraRenderState;", "renderer.state.level.CameraRenderState;")
    rename("26.1", "renderer.state.WeatherRenderState;", "renderer.state.level.WeatherRenderState;")
    // Full brightness moved from LightTexture to a utility class of its own in 26.1.
    rename("26.1", "client.renderer.LightTexture;", "util.LightCoordsUtil;")
    rename("26.1", "LightTexture.FULL_BRIGHT", "LightCoordsUtil.FULL_BRIGHT")
    rename("26.1", "new ChunkPos(center)", "ChunkPos.containing(center)")
    rename("26.1", "ChunkPos::toLong", "ChunkPos::pack")
    rename("1.21.11", "camera.getPosition()", "camera.position()")
    rename("1.21.11", "camera.getLookVector()", "camera.forwardVector()")
    // Camera's getters lost their "get" in 1.21.11, GameRenderer's in 26.2. Two rules over the same text would have
    // only one applied, so these split the chained call between them, at "getMain|Camera()".
    rename("1.21.11", "Camera().getPosition()", "Camera().position()")
    rename("26.2", "gameRenderer.getMain", "gameRenderer.main")
    rename("26.2", "gameRenderer.getGameRenderState()", "gameRenderer.gameRenderState()")
    rename("26.1", "client.gui.GuiGraphics;", "client.gui.GuiGraphicsExtractor;")
    rename("26.1", "GuiGraphics graphics", "GuiGraphicsExtractor graphics")
    rename("26.1", "graphics.drawString(", "graphics.text(")
    rename("26.1", "graphics.drawCenteredString(", "graphics.centeredText(")
    rename("26.1", "graphics.renderItem(", "graphics.item(")
    // Fabric API took up Mojang's names along with the game in 26.1.
    rename("26.1", "PayloadTypeRegistry.playS2C()", "PayloadTypeRegistry.clientboundPlay()")
    rename("26.1", "PayloadTypeRegistry.playC2S()", "PayloadTypeRegistry.serverboundPlay()")
    rename("26.1", "ServerWorldEvents", "ServerLevelEvents")
    rename("26.1", "END_WORLD_TICK", "END_LEVEL_TICK")
    rename("26.1", "ParticleFactoryRegistry", "ParticleProviderRegistry")
    rename("26.1", "itemgroup.v1.ItemGroupEvents", "creativetab.v1.CreativeModeTabEvents")
    rename("26.1", "ItemGroupEvents.modifyEntriesEvent(tab).register(entries -> entries.accept(", "CreativeModeTabEvents.modifyOutputEvent(tab).register(output -> output.accept(")
    rename("26.3", "PushReaction.BLOCK", "PushReaction.IMMOVEABLE")
    rename("26.3", ".hurtMarked", ".syncVelocity")
    rename("26.3", "packet.getX(), packet.getY(), packet.getZ()", "packet.x(), packet.y(), packet.z()")
    rename("26.3", ".mulPose(Axis.", ".rotate(Axis.")
    // 26.3 moves the GPU classes to their own library.
    rename("26.3", "com.mojang.blaze3d.buffers.", "com.mojang.renderpearl.api.buffers.")
    rename("26.3", "com.mojang.blaze3d.systems.GpuDevice;", "com.mojang.renderpearl.api.device.GpuDevice;")
    rename("26.3", "com.mojang.blaze3d.systems.RenderPass;", "com.mojang.renderpearl.api.commands.RenderPass;")
    rename("26.3", "com.mojang.blaze3d.PrimitiveTopology;", "com.mojang.renderpearl.api.pipeline.PrimitiveTopology;")
    rename("26.3", "com.mojang.blaze3d.platform.BlendFactor;", "com.mojang.renderpearl.api.pipeline.BlendFactor;")
    rename("26.3", "com.mojang.blaze3d.pipeline.BlendFunction;", "com.mojang.renderpearl.api.pipeline.BlendFunction;")
    rename("26.3", "com.mojang.blaze3d.pipeline.ColorTargetState;", "com.mojang.renderpearl.api.pipeline.ColorTargetState;")
    // 26.4 moves these two back.
    rename("26.3", "26.4", "com.mojang.blaze3d.pipeline.RenderPipeline;", "com.mojang.renderpearl.api.pipeline.RenderPipeline;")
    rename("26.3", "26.4", "com.mojang.blaze3d.vertex.VertexFormat;", "com.mojang.renderpearl.api.vertex.VertexFormat;")
    rename("26.4", "client.renderer.RenderPipelines;", "client.renderer.pipeline.RenderPipelines;")
    rename("26.4", "RenderPipelines.GUI_TEXTURED", "GuiPipeline.TEXTURED")
    rename("26.4", "isHoveredOrFocused()", "isHighlighted()")
    rename("26.4", ".getFluidInCamera()", ".getFogType()")
    rename("26.4", "getUpdateTag(HolderLookup.Provider registries)", "getUpdateTag(HolderGetter.Provider registries)")
    rename("26.4", "Fluids.WATER.getSource(false)", "Fluids.WATER.getSource()")
    rename("26.4", "ParticleTypes.BUBBLE_COLUMN_UP", "BubbleColumnUpParticleOptions.HALF_POP")
    // 26.4 compiles a pipeline for the pass it is drawn in, picks the sky's pipelines by element, and hands out
    // textures as handles to their view and sampler.
    rename("26.4", "RenderSystem.getCompiledPipeline(pipeline)", "RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass())")
    rename("26.4", "RenderPipelines.CELESTIAL", "RenderPipelines.sky(new RenderPipelines.SkyParameters(SkyRenderer.SkyElement.CELESTIAL))")
    rename("26.4", "client.renderer.texture.AbstractTexture;", "client.renderer.texture.TextureHandle;")
    rename("26.4", "AbstractTexture texture", "TextureHandle texture")
    rename("26.4", "texture.getTextureView(), texture.getSampler()", "texture.textureView(), texture.sampler()")
    rename("26.4", "transforms, celestialsAtlas, quad", "transforms, celestialsAtlas.getTexture(), quad")
    // 26.4 puts the frame's partial tick on the graphics the HUD is drawn with, and entity renderers in a registry of
    // the game's, in place of Fabric API's.
    rename("26.4", "RenderGuiEvent", "RenderHudEvent")
    rename("26.4", "event.getGuiGraphics(), event.getPartialTick()", "event.getGuiGraphics(), event.getGuiGraphics().deltaTracker()")
    rename("26.4", "addLast(layer, AtomicBombsClient::onRenderGui)", "addLast(layer, graphics -> AtomicBombsClient.onRenderGui(graphics, graphics.deltaTracker()))")
    rename("26.4", "EntityRendererRegistry::register", "AtomicBombsClient::registerEntityRenderer")
    // 26.4 makes block sounds data: a block names its sound set by key.
    rename("26.4", "world.level.block.SoundType;", "world.level.block.sounds.BlockSoundSets;")
    rename("26.4", ".sound(SoundType.", ".sound(BlockSoundSets.")
}
