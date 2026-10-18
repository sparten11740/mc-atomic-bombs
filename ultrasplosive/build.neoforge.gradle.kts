// Builds one NeoForge node of the Stonecutter tree (versions/<minecraft>-neoforge); see stonecutter.gradle.kts.
plugins {
    `java-library`
    id("net.neoforged.moddev")
}

// Each property is read from the gradle.properties that declares it: this build's own (Minecraft and loader versions),
// the tree's (the mod's id, name and version) or the repository's (the licence). Gradle 10 drops looking them up
// through parent projects implicitly.
fun prop(name: String) = property(name).toString()
fun treeProp(name: String) = parent!!.property(name).toString()
fun repoProp(name: String) = rootProject.property(name).toString()

val modId = treeProp("mod_id")
val minecraft = prop("minecraft_version")
val treeDir = parent!!.projectDir

version = "${treeProp("mod_version")}+$minecraft-neoforge"
group = treeProp("mod_group_id")

base {
    archivesName = modId
}

// Every mod's jar lands in the root build/libs, which is also the UltrasplosiveTest share players fetch from.
tasks.jar {
    destinationDirectory = rootProject.layout.buildDirectory.dir("libs")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(prop("java_version").toInt())
}

// The other loader's half of the mod (its entry points, event wiring and mixins) is left out of this build.
sourceSets.main {
    java.exclude("dev/ultrasplosive/platform/fabric/**")
}

repositories {
    maven("https://api.modrinth.com/maven") {
        content { includeGroup("maven.modrinth") }
    }
}

// Optional integrations: compiled against, never bundled or required. The code that uses them only loads when
// the other mod is installed.
dependencies {
    compileOnly("maven.modrinth:supplementaries:${prop("supplementaries_version")}")
    compileOnly("maven.modrinth:moonlight:${prop("moonlight_version")}")
}

neoForge {
    version = prop("neo_version")

    parchment {
        minecraftVersion = prop("parchment_minecraft_version")
        mappingsVersion = prop("parchment_mappings_version")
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

val generateModMetadata = tasks.register<ProcessResources>("generateModMetadata") {
    val properties = mapOf(
        "mod_id" to modId,
        "mod_name" to treeProp("mod_name"),
        "mod_version" to treeProp("mod_version"),
        "mod_license" to repoProp("mod_license"),
        "loader_version_range" to prop("loader_version_range"),
        "neo_version" to prop("neo_version"),
        "minecraft_version_range" to prop("minecraft_version_range"),
        "supplementaries_version_range" to "[${prop("supplementaries_version")},)",
    )
    inputs.properties(properties)
    expand(properties)
    from(treeDir.resolve("src/main/templates")) {
        include("META-INF/neoforge.mods.toml")
    }
    into(layout.buildDirectory.dir("generated/sources/modMetadata"))
}

sourceSets.main {
    resources.srcDir(generateModMetadata)
}
neoForge.ideSyncTask(generateModMetadata)

tasks.processResources {
    exclude("$modId-fabric.mixins.json")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}
