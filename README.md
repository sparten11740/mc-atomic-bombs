# <img src="docs/icon.png" alt="" width="48" height="48" align="absmiddle"> Atomic Bombs

Minecraft mods for NeoForge and Fabric, on 1.21.1, 1.21.11, 26.1.2, 26.2, 26.3 and 26.4 (26.4.1 on Fabric), for
spectacular explosions: a Fat Man nuke with a mushroom cloud, a crater over 150 blocks across, burning forests, black
rain and fallout, a small seeker version that hunts players or mobs, and Sundial, a 10-gigaton bomb that ruins the land
for 10,000 blocks and plunges the world into a permanent nuclear winter.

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
atomicbombs:status until active==0`. Without it nothing changes: Blockpilot is optional. It has builds for every
Minecraft version and loader these mods are built for.

## License

Apache-2.0 or MIT, at your option; see [LICENSE-APACHE](LICENSE-APACHE) and [LICENSE-MIT](LICENSE-MIT). Neither
license covers the name Atomic Bombs: forks need a name of their own. The sounds are synthesised or adapted from
public-domain recordings; [`atomicbombs/AUDIO_CREDITS.md`](atomicbombs/AUDIO_CREDITS.md) lists each with its source.

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
