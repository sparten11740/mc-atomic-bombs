// What both loaders' builds of a node share: the jar's version, name and licences, the toolchain, the sources it
// leaves out or adds, the optional integrations both compile against, the generated mod metadata and the unit tests.
// Applied by build.neoforge.gradle.kts and build.fabric.gradle.kts after their plugins; the loader is read from the
// node's name (<minecraft>-<loader>). Before applying it a build sets modMetadataTemplate, its metadata file under
// src/main/templates, and modMetadataProperties, what that file needs beyond the fields both loaders fill in; after,
// it can read back modId and withSupplementaries.

// Each property is read from the gradle.properties that declares it: this build's own (Minecraft and loader versions),
// the tree's (the mod's id, name and version) or the repository's (the licence). Gradle 10 drops looking them up
// through parent projects implicitly.
fun prop(name: String) = property(name).toString()
fun treeProp(name: String) = parent!!.property(name).toString()
fun repoProp(name: String) = rootProject.property(name).toString()

val loader = name.substringAfter('-')
val otherLoader = if (loader == "neoforge") "fabric" else "neoforge"
val modId = treeProp("mod_id")
val treeDir = parent!!.projectDir
val modMetadataTemplate: String by extra
val modMetadataProperties: Map<String, Any> by extra
// Supplementaries is only compiled against on the versions it has a release for (the same property as the
// `supplementaries` constant in stonecutter.gradle.kts).
val withSupplementaries = findProperty("supplementaries") == "true"
// The mixin configs this build ships: the one both loaders share (on versions that have one) and the loader's own.
val mixinConfigs = listOf("$modId.mixins.json", "$modId-$loader.mixins.json").filter { config ->
    listOf("main", prop("version_sources")).any { treeDir.resolve("src/$it/resources/$config").exists() }
}
extra["modId"] = modId
extra["withSupplementaries"] = withSupplementaries

version = "${treeProp("mod_version")}+${prop("minecraft_version")}-$loader"
group = treeProp("mod_group_id")

the<BasePluginExtension>().archivesName = treeProp("archives_name")

// Both licenses, named so they can't clash with another jar's.
tasks.named<Jar>("jar") {
    from(rootProject.files("LICENSE-APACHE", "LICENSE-MIT")) { rename { "${it}_$modId" } }
}

the<JavaPluginExtension>().toolchain.languageVersion = JavaLanguageVersion.of(prop("java_version").toInt())

val sourceSets = the<SourceSetContainer>()
sourceSets.named("main") {
    // The other loader's half of the mod (its entry points, event wiring and mixins) is left out of this build.
    java.exclude("dev/atomicbombs/platform/$otherLoader/**")
    // Data in a format that changed between versions (recipes and the advancements that unlock them): one copy per
    // format, which a range of versions reads.
    resources.srcDir(treeDir.resolve("src/data-${prop("data_sources")}/resources"))
    if (!withSupplementaries) {
        java.exclude("dev/atomicbombs/compat/supplementaries/SupplementariesCompat.java")
        java.exclude("dev/atomicbombs/platform/$loader/SupplementariesHook.java")
    }
}
// What differs too much between Minecraft versions to share across all of them (mixins, renderers): one tree per range.
apply(from = treeDir.resolve("version-sources.gradle.kts"))

repositories {
    maven("https://api.modrinth.com/maven") {
        content { includeGroup("maven.modrinth") }
    }
}

dependencies {
    // Blockpilot's API, for client.compat, which only loads when Blockpilot is installed. It has no public Maven
    // repository, so the jar is checked in; it holds no Minecraft or loader types and serves every node.
    "compileOnly"(fileTree(treeDir.resolve("libs")))
}

val generateModMetadata = tasks.register<ProcessResources>("generateModMetadata") {
    val properties = mapOf(
        "mod_id" to modId,
        "mod_name" to treeProp("mod_name"),
        "mod_version" to treeProp("mod_version"),
        "mod_license" to repoProp("mod_license"),
        "minecraft_version_range" to prop("minecraft_version_range"),
        "with_supplementaries" to withSupplementaries,
        "mixin_configs" to mixinConfigs,
    ) + modMetadataProperties
    inputs.properties(properties)
    expand(properties)
    from(treeDir.resolve("src/main/templates")) {
        include(modMetadataTemplate)
    }
    into(layout.buildDirectory.dir("generated/sources/modMetadata"))
}

sourceSets.named("main") {
    resources.srcDir(generateModMetadata)
}

tasks.named<ProcessResources>("processResources") {
    exclude("$modId-$otherLoader.mixins.json")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

// Unit tests for the logic that runs without a game (src/test), on every node.
dependencies {
    "testImplementation"(platform("org.junit:junit-bom:5.11.4"))
    "testImplementation"("org.junit.jupiter:junit-jupiter")
    "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
}

tasks.named<Test>("test") {
    useJUnitPlatform()
}
