plugins {
    id("dev.kikugie.stonecutter")
}

// The node the IDE shows and runs; switch with the "Set active project to ..." tasks.
stonecutter active "1.21.1-neoforge"

stonecutter parameters {
    // `//? if fabric` and `//? if neoforge` in the sources, from the loader half of the node's name.
    constants.match(current.project.substringAfterLast('-'), "fabric", "neoforge")
    // `//? if supplementaries` around the code that needs that mod, on the versions it has a release for. The build
    // scripts make the same check to pick its dependencies and leave out its hooks.
    constants["supplementaries"] = project.hasProperty("supplementaries_version") || project.hasProperty("supplementaries_modrinth_id")

    // Plain renames, swapped in for the versions that have them; the sources keep the names of the version they are
    // checked in for (vcsVersion in settings.gradle.kts). Switching the active version swaps them back, so each new
    // text must not appear in code both versions share. Changes beyond a rename go in `//? if` blocks instead.
    fun rename(since: String, from: String, to: String) =
        replacements.string(current.parsed >= since) { replace(from, to) }
    rename("1.21.2", ".setUnsaved(true)", ".markUnsaved()")
    rename("1.21.2", ".isSolidRender(level, pos)", ".isSolidRender()")
    rename("1.21.2", "living.hurt(level.damageSources()", "living.hurtServer(level, level.damageSources()")
    // Only Entity's moveTo became snapTo; PathNavigation's (SundialPanic) kept its name, so these name the callers.
    rename("1.21.5", "bomb.moveTo(", "bomb.snapTo(")
    rename("1.21.5", "bolt.moveTo(", "bolt.snapTo(")
    rename("1.21.11", "ResourceLocation", "Identifier")
    rename("1.21.11", "world.entity.vehicle.MinecartTNT", "world.entity.vehicle.minecart.MinecartTNT")
    rename("1.21.11", "projectile.ThrowableItemProjectile", "projectile.throwableitemprojectile.ThrowableItemProjectile")
    rename("1.21.11", "world.entity.monster.Skeleton;", "world.entity.monster.skeleton.Skeleton;")
    rename("26.1", "new ChunkPos(center)", "ChunkPos.containing(center)")
    rename("26.1", "ChunkPos::toLong", "ChunkPos::pack")
    rename("26.1", "camera.getPosition()", "camera.position()")
    rename("26.1", "camera.getLookVector()", "camera.forwardVector()")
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
    rename("26.2", "gameRenderer.getMainCamera().getPosition()", "gameRenderer.mainCamera().position()")
}
