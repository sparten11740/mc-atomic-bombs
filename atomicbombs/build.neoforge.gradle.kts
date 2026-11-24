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
// Supplementaries is only compiled against on the versions it has a release for (the same property as the
// `supplementaries` constant in stonecutter.gradle.kts).
val withSupplementaries = findProperty("supplementaries") == "true"
// The mixin configs this build ships: the one both loaders share (on versions that have one) and the loader's own.
val mixinConfigs = listOf("$modId.mixins.json", "$modId-neoforge.mixins.json").filter { config ->
    listOf("main", prop("version_sources")).any { treeDir.resolve("src/$it/resources/$config").exists() }
}

version = "${treeProp("mod_version")}+$minecraft-neoforge"
group = treeProp("mod_group_id")

base {
    archivesName = treeProp("archives_name")
}

// Every mod's jar lands in the root build/libs, which is also the UltrasplosiveTest share players fetch from.
tasks.jar {
    destinationDirectory = rootProject.layout.buildDirectory.dir("libs")
    // Both licenses, named so they can't clash with another jar's.
    from(rootProject.files("LICENSE-APACHE", "LICENSE-MIT")) { rename { "${it}_$modId" } }
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(prop("java_version").toInt())
}

sourceSets.main {
    // The other loader's half of the mod (its entry points, event wiring and mixins) is left out of this build.
    java.exclude("dev/atomicbombs/platform/fabric/**")
    // Data in a format that changed between versions (recipes and the advancements that unlock them): one copy per
    // format, which a range of versions reads.
    resources.srcDir(treeDir.resolve("src/data-${prop("data_sources")}/resources"))
    if (!withSupplementaries) {
        java.exclude("dev/atomicbombs/compat/supplementaries/SupplementariesCompat.java")
        java.exclude("dev/atomicbombs/platform/neoforge/SupplementariesHook.java")
    }
}
// What differs too much between Minecraft versions to share across all of them (mixins, renderers): one tree per range.
apply(from = treeDir.resolve("version-sources.gradle.kts"))

repositories {
    maven("https://api.modrinth.com/maven") {
        content { includeGroup("maven.modrinth") }
    }
}

// Optional integrations: compiled against, never bundled or required. The code that uses them only loads when
// the other mod is installed.
dependencies {
    // Blockpilot's API, for compat.blockpilot, which only loads when Blockpilot is installed. It has no public Maven
    // repository, so the jar is checked in; it holds no Minecraft or loader types and serves every node.
    compileOnly(fileTree(treeDir.resolve("libs")))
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

val generateModMetadata = tasks.register<ProcessResources>("generateModMetadata") {
    val properties = mapOf(
        "mod_id" to modId,
        "mod_name" to treeProp("mod_name"),
        "mod_version" to treeProp("mod_version"),
        "mod_license" to repoProp("mod_license"),
        "loader_version_range" to prop("loader_version_range"),
        "neo_version" to prop("neo_version"),
        "minecraft_version_range" to prop("minecraft_version_range"),
        "with_supplementaries" to withSupplementaries,
        "mixin_configs" to mixinConfigs,
        "supplementaries_version_range" to if (withSupplementaries) "[${prop("supplementaries_version")},)" else "",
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

// Unit tests for the logic that runs without a game (src/test), on every node.
dependencies {
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
neoForge.addModdingDependenciesTo(sourceSets.test.get())

tasks.test {
    useJUnitPlatform()
}
