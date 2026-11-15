// Adds the tree of sources that differ too much between Minecraft versions to share across all of them (mixins,
// renderers) to a node's main source set: src/<version_sources>/. It is a source set of its own only so that it goes
// through Stonecutter like src/main, with `//? if` and the rename rules, and one tree can serve a range of versions;
// its classes and resources are built as part of main, as the two depend on each other. Applied by both loaders'
// builds.
val sourceSets = the<SourceSetContainer>()
val tree = property("version_sources").toString()
val sources = sourceSets.create(tree)

sourceSets["main"].java.srcDir(sources.java.sourceDirectories)
sourceSets["main"].resources.srcDir(sources.resources.sourceDirectories)
tasks.named(sources.compileJavaTaskName) {
    enabled = false
}
// Switching the active node writes its sources back to src/, but a tree isn't on every node: switching to 1.21.11 and
// back to 1.21.1 would leave src/26.2/ as 1.21.11 had it. So the tree is never rewritten: the other nodes read its
// conditions as checked in, and the active node compiles it as it stands, which only works on the version it is
// written for. Only 1.21.1 and 26.2 nodes can be the active one. The task's name capitalises the tree's.
tasks.matching { it.name == "stonecutterMerge${tree.replaceFirstChar(Char::uppercase)}" }.configureEach {
    enabled = false
}
