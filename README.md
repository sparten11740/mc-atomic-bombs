# <img src="docs/icon.png" alt="" width="48" height="48" align="absmiddle"> Atomic Bombs

Minecraft mods for NeoForge and Fabric, on 1.21.1 and 26.2, for spectacular explosions: a Fat Man nuke with a mushroom cloud, a 60-block crater, burning
forests, black rain and fallout, a small seeker version that hunts players or mobs, and Sundial, a 10-gigaton bomb
that ruins the land for 10,000 blocks and plunges the world into a permanent nuclear winter.

![A mushroom cloud rising over burning woods](docs/screenshots/mushroom-cloud.jpg)

Gradle monorepo, one subproject per mod:

| Project | Description |
| --- | --- |
| [`atomicbombs`](atomicbombs/README.md) | The Fat Man, the Creative Fat Man, the Fat Man Seeker and Sundial; optional Supplementaries cannon support. NeoForge and Fabric. |
| [`atomicbombs-cbc`](atomicbombs-cbc/README.md) | Add-on: a nuclear shell for Create Big Cannons. NeoForge, 1.21.1 only. |

<table>
  <tr>
    <td><img src="docs/screenshots/countdown.jpg" alt="An armed Fat Man counting down"></td>
    <td><img src="docs/screenshots/crater.jpg" alt="The crater a Fat Man leaves behind"></td>
    <td><img src="docs/screenshots/bouncer.jpg" alt="A Fat Man Seeker bouncing after its target"></td>
  </tr>
</table>

## Blockpilot

With [Blockpilot](https://github.com/sparten11740/mc-blockpilot) installed, agents and scripts also get `atomicbombs:*`
commands to set off, arm and list bombs and to wait on a blast, e.g. `atomicbombs:detonate ~0,0,80 yield=2; wait
atomicbombs:status until active==0`. Without it nothing changes: Blockpilot is optional. It has no 26.2 build yet, so
this works on 1.21.1 for now.

## Building

Gradle runs on JDK 25 and fetches it, and the JDK each build compiles with, by itself.

```sh
./gradlew build
```

Every mod's jar is written to `build/libs/`, tagged with the Minecraft version and loader it is for, e.g.
`atomic-bombs-0.3.0-alpha.56+26.2-fabric.jar`.

The core mod is one source tree built once per Minecraft version and loader with
[Stonecutter](https://stonecutter.kikugie.dev/): each build is a subproject named `<minecraft>-<loader>` under
`atomicbombs/versions/`, with its own `gradle.properties`. Loader-specific code lives in
`dev.atomicbombs.platform.neoforge` and `.fabric`, and only goes into that loader's jar; the rest of the mod reaches
the loader through `Platform` and `ClientPlatform`. Code that differs between builds inside a shared file is marked
with Stonecutter comments such as `//? if neoforge {` or `//? if >=26.1 {`, and plain renames between versions are listed in
`atomicbombs/stonecutter.gradle.kts`. Files that differ too much between versions for that (the entity renderers,
most mixins) have a copy per version in `atomicbombs/src/<version>/`, which the builds for that version add (their
`version_sources`). Data files whose format changed between versions (the recipes) have a copy per format instead, in
`atomicbombs/src/data-<version>/`, named for the first version that reads it; each build adds the one its
`data_sources` names, so a new Minecraft version only needs that property set.

## License

All Rights Reserved. Audio licences are listed in [`atomicbombs/AUDIO_CREDITS.md`](atomicbombs/AUDIO_CREDITS.md).

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
