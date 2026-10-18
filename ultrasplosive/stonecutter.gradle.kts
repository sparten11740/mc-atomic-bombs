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
}
