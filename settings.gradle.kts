pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/") { name = "Fabric" }
        maven("https://maven.neoforged.net/releases/") { name = "NeoForged" }
        maven("https://maven.kikugie.dev/releases") { name = "KikuGie" }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("dev.kikugie.stonecutter") version "0.9.8"
}

rootProject.name = "atomicbombs-monorepo"

// A clone's first build turns on the repository's git hooks (.githooks), unless core.hooksPath is set already.
if (settingsDir.resolve(".git").exists()) {
    fun git(vararg args: String) = providers.exec {
        workingDir = settingsDir
        commandLine("git", *args)
        isIgnoreExitValue = true
    }
    if (git("config", "--get", "core.hooksPath").standardOutput.asText.get().isBlank()) {
        git("config", "core.hooksPath", ".githooks").result.get()
    }
}

// Atomic Bombs itself is built once per Minecraft version and loader from the one source tree: each node is
// named <minecraft>-<loader> and built by that loader's script. See atomicbombs/stonecutter.gradle.kts.
stonecutter {
    create("atomicbombs") {
        fun target(minecraft: String, vararg loaders: String) = loaders.forEach { loader ->
            version("$minecraft-$loader", minecraft).buildscript = "build.$loader.gradle.kts"
        }

        target("1.21.1", "neoforge", "fabric")
        target("1.21.11", "neoforge", "fabric")
        target("26.1.2", "neoforge", "fabric")
        target("26.2", "neoforge", "fabric")
        target("26.3", "neoforge", "fabric")
        target("26.4", "neoforge", "fabric")

        vcsVersion = "1.21.1-neoforge"
    }
}

// Add-ons that integrate the mod with other mods; each builds for the one version and loader those mods ship for.
include("atomicbombs-cbc")
