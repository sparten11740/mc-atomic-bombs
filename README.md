# Ultrasplosive

NeoForge 1.21.1 mods for spectacular explosions: a Fat Man nuke with a mushroom cloud, a 60-block crater, burning
forests, black rain and fallout, plus a small seeker version that hunts players or mobs.

![A mushroom cloud rising over a snowy taiga valley](docs/screenshots/mushroom-cloud.jpg)

Gradle monorepo, one subproject per mod:

| Project | Description |
| --- | --- |
| [`ultrasplosive`](ultrasplosive/README.md) | The Fat Man, the Creative Fat Man and the Fat Man Seeker; optional Supplementaries cannon support. |
| [`ultrasplosive-cbc`](ultrasplosive-cbc/README.md) | Add-on: a nuclear shell for Create Big Cannons. |

<table>
  <tr>
    <td><img src="docs/screenshots/countdown.jpg" alt="An armed Fat Man counting down"></td>
    <td><img src="docs/screenshots/crater.jpg" alt="The crater a Fat Man leaves behind"></td>
    <td><img src="docs/screenshots/bouncer.jpg" alt="A Fat Man Seeker bouncing after its target"></td>
  </tr>
</table>

## Building

Requires JDK 21 (Gradle can fetch it).

```sh
./gradlew build
```

Every mod's jar is written to `build/libs/`.

## License

All Rights Reserved. Audio licences are listed in [`ultrasplosive/AUDIO_CREDITS.md`](ultrasplosive/AUDIO_CREDITS.md).
