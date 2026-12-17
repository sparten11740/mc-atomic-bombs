# Releasing

Set `mod_version` in `atomicbombs/gradle.properties` (and in `atomicbombs-cbc/gradle.properties` when the add-on
changed), head the release's section of `CHANGELOG.md` `## <version> (<date>)`, commit them as
`chore(release): <version>`, and push a tag `v<version>`.

The `release` workflow (`.github/workflows/release.yml`) checks that the tag matches `mod_version` and that the
changelog has the section, runs everything the `build` workflow checks on the tagged commit (the generated models,
textures and icon, every node and the add-on built with their tests, every jar booted on real servers by
`tools/boot.mjs`), and uploads the released nodes' Atomic Bombs jars to CurseForge with
[mod-publish-actions](https://github.com/sparten11740/mod-publish-actions). Once the uploads have gone through, it
creates the GitHub release with those jars and the Create Big Cannons add-on's, which goes out on GitHub only. The
notes on both are the changelog's section. A version ending in `-alpha…` or `-beta…` goes out as that release type,
anything else as a release.

The upload jobs run in the `release` environment, which holds the secret `CURSEFORGE_TOKEN` and the variable
`CURSEFORGE_PROJECT_ID`. When an upload fails, fix its cause and use Re-run failed jobs on the run: the uploads that
went through stay done, and the GitHub release follows.

Only nodes built against a released Minecraft go out (`node tools/nodes.mjs --released-jars` lists their jars). A node
built against a snapshot, pre-release or release candidate, whose `minecraft_version` has a dash (`26.4-pre-3`), is
built, tested and booted like the others but left out, until its `minecraft_version` names the release. Then it needs a
row in the workflow's `curseforge` matrix: the Minecraft version its jar is named for, its loader and Java version,
Fabric API as a dependency on Fabric, and as `game-versions` every version it runs on when that is more than the one.
`node tools/boot.mjs [node...]` boots the jars in `build/libs` locally, as CI does; build them first with
`./gradlew build`.

A Fabric jar that runs on a newer Minecraft patch too needs no node of its own: widen its node's
`minecraft_version_range`, and name the patch and its Fabric API in `boot_minecraft_version` and
`boot_fabric_api_version`, so it is booted there as well.
