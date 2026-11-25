// Builds one NeoForge node of the Stonecutter tree (versions/<minecraft>-neoforge); see stonecutter.gradle.kts and,
// for what both loaders share, common.gradle.kts.
plugins {
    `java-library`
    id("net.neoforged.moddev")
}

fun prop(name: String) = property(name).toString()

extra["modMetadataTemplate"] = "META-INF/neoforge.mods.toml"
extra["modMetadataProperties"] = mapOf(
    "loader_version_range" to prop("loader_version_range"),
    "neo_version" to prop("neo_version"),
    "supplementaries_version_range" to (findProperty("supplementaries_version")?.let { "[$it,)" } ?: ""),
)
apply(from = parent!!.projectDir.resolve("common.gradle.kts"))
val modId: String by extra
val withSupplementaries: Boolean by extra

// Every mod's jar lands in the root build/libs, which is also the UltrasplosiveTest share players fetch from.
tasks.jar {
    destinationDirectory = rootProject.layout.buildDirectory.dir("libs")
}

// Optional integrations: compiled against, never bundled or required. The code that uses them only loads when
// the other mod is installed.
dependencies {
    if (withSupplementaries) {
        compileOnly("maven.modrinth:supplementaries:${prop("supplementaries_version")}")
        compileOnly("maven.modrinth:moonlight:${prop("moonlight_version")}")
    }
}

neoForge {
    version = prop("neo_version")

    // Parameter names for the obfuscated releases up to 1.21.x; from 26.1 on the game ships with its own.
    if (hasProperty("parchment_mappings_version")) {
        parchment {
            minecraftVersion = prop("parchment_minecraft_version")
            mappingsVersion = prop("parchment_mappings_version")
        }
    }

    runs {
        register("client") {
            client()
        }
        register("server") {
            server()
            programArgument("--nogui")
        }
    }

    mods {
        register(modId) {
            sourceSet(sourceSets.main.get())
        }
    }
}

neoForge.ideSyncTask(tasks.named("generateModMetadata"))
neoForge.addModdingDependenciesTo(sourceSets.test.get())
