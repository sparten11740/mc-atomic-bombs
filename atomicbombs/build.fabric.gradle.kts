// Builds one Fabric node of the Stonecutter tree (versions/<minecraft>-fabric); see stonecutter.gradle.kts and, for
// what both loaders share, common.gradle.kts.
plugins {
    `java-library`
    // The Fabric Loom variant this node needs (see the root build.gradle.kts).
    id("dev.kikugie.loom-back-compat")
}

fun prop(name: String) = property(name).toString()

extra["modMetadataTemplate"] = "fabric.mod.json"
extra["modMetadataProperties"] = mapOf(
    "fabric_loader_min_version" to prop("fabric_loader_min_version"),
    "fabric_api_version" to prop("fabric_api_version").substringBefore('+'),
    "java_version" to prop("java_version"),
)
apply(from = parent!!.projectDir.resolve("common.gradle.kts"))
val withSupplementaries: Boolean by extra

// Every mod's jar lands in the root build/libs, which is also the UltrasplosiveTest share players fetch from; it is
// made from the plain jar, which carries the licences (common.gradle.kts).
loomx.modJar {
    destinationDirectory = rootProject.layout.buildDirectory.dir("libs")
}

repositories {
    maven("https://maven.parchmentmc.org") {
        content { includeGroup("org.parchmentmc.data") }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:${prop("minecraft_version")}")
    // Releases from 26.1 on ship with Mojang's names; older ones are mapped to them, with Parchment's parameter names.
    if (!project.loomx.isUnobfuscated) {
        mappings(loom.layered {
            officialMojangMappings()
            parchment("org.parchmentmc.data:parchment-${prop("parchment_minecraft_version")}:${prop("parchment_mappings_version")}@zip")
        })
    }
    modImplementation("net.fabricmc:fabric-loader:${prop("fabric_loader_version")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${prop("fabric_api_version")}")
    // @Nullable, which NeoForge brings along and Fabric does not.
    compileOnly("com.google.code.findbugs:jsr305:3.0.2")

    // Optional integrations: compiled against, never bundled or required. The code that uses them only loads when
    // the other mod is installed.
    if (withSupplementaries) {
        modCompileOnly("maven.modrinth:supplementaries:${prop("supplementaries_modrinth_id")}")
        modCompileOnly("maven.modrinth:moonlight:${prop("moonlight_modrinth_id")}")
    }
}

loom {
    runs {
        named("client") {
            runDirectory = layout.projectDirectory.dir("run")
        }
        named("server") {
            runDirectory = layout.projectDirectory.dir("run")
        }
    }
}
