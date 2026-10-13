# Ultrasplosive

The core mod. Adds the **Fat Man**, a 2x2x4 multiblock nuke.

- Arm it with the lever; after the countdown it detonates with a flash, blast wave, mushroom cloud, crater (sand fuses to glass, water boils away like land), fires, black rain and radioactive fallout with a Geiger counter.
- **Creative Fat Man** has a control panel for yield (0.25x-3x), fuse, fires, crater and fallout time.
- **Fat Man Seeker** is a quarter-size Fat Man in a single block. Click it to open its control panel: tick Players,
  Mobs or both, pick a mode, and press the red button. After 5 seconds it hunts the
  nearest such target within 50 blocks, beeping faster as it closes in:
  - **Bouncer** hops toward the target, aiming each hop at where the target will be when it lands. It can only
    steer on the ground, so a well-timed sidestep makes it overshoot, and it ricochets off walls and ceilings.
  - **Burrower** drills in nose first and tunnels under the surface, throwing up dirt, turns toward the target with
    a limited turn rate, winds up under it (a burst of debris and a dig sound) and bursts out. If nothing is in reach
    by then it dives again.

  Once a matching target (creative players and whoever armed it included) is within 3 blocks it stops and counts
  down for 2 seconds: if someone is still that close at the end it detonates, otherwise it stands down, waits 2 seconds
  and chases again. It also goes off on its own 60 seconds after arming. Its blast is always the smallest Fat Man's
  (0.25x, a crater of about 15 blocks). Its blast never brings a storm. Sneak-use it above ground to defuse it.
- Optional [Supplementaries](https://modrinth.com/mod/supplementaries) integration: its cannon can fire either bomb.

## Requirements

Minecraft 1.21.1, NeoForge 21.1.248+.

## Development

```sh
./gradlew :ultrasplosive:runClient
```

Models and audio are generated from sources in [`tools/`](tools/README.md). Sound credits: [`AUDIO_CREDITS.md`](AUDIO_CREDITS.md).
