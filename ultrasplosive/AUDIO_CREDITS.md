# Audio credits

All in-game clips live in `src/main/resources/assets/ultrasplosive/sounds/`. The
unmodified source recordings are preserved in `tools/audio/`, and each clip is
regenerated from its source by a script in `tools/` (`node tools/<script>.mjs`,
with FFmpeg available in `PATH` or set via `FFMPEG_PATH`). The licence status of
each recording is independent of the mod's code licence.

## `nuke_blast.ogg`

Adapted from **"R09-52 Huge Explosion with Long Decay"** in the
[Red Library: Explosions](https://archive.org/details/Red_Library_Explosions)
collection on the Internet Archive: digitised sound-effect tapes from the USC
Cinema / Sunset Editorial collection, provided by Craig Smith of USC and
released under **CC0 1.0 Universal** (public domain dedication).

- Source: `tools/audio/red-library-R09-52-huge-explosion-with-long-decay.flac`
  (SHA-256 `d75d13ceb9d1c315b88e47613e770c79efeb85a33ac81a1134687e21a3e5f234`)
- Script: `tools/generate_nuke_blast.mjs`
- Processing: slowed ~11%, high-passed, bass-boosted, compressed, peak-limited,
  trimmed to ~14 s with a fade on the tail.

## `nuke_siren.ogg`

Adapted from
[Civil-defense-siren-waver.ogg](https://commons.wikimedia.org/wiki/File:Civil-defense-siren-waver.ogg),
a field recording of a civil defense siren in St. Paul, Minnesota by Wikimedia
Commons user Techtonic (2008), released into the **public domain** (PD-self).

- Source: `tools/audio/civil-defense-siren-waver.ogg`
  (SHA-256 `b5b68e742939dc5b493fc4eb3961a1da78076eeac4996d16ae1cb77f5b0455f1`)
- Script: `tools/generate_nuke_siren.mjs`
- Processing: the siren's spin-up and first wail (10 s) cut from the recording,
  high-passed, compressed, peak-limited and faded.

## `nuke_geiger.ogg`

Synthesised from scratch by `tools/generate_nuke_geiger.mjs`; no third-party
recordings are used.

## `nuke_wind.ogg`, `nuke_rumble.ogg`, `nuke_tinnitus.ogg`, `winter_wind.ogg`

Synthesised from scratch by `tools/generate_nuke_ambience.mjs` (filtered noise
and sine tones); no third-party recordings are used.

## `sundial_siren.ogg`

Derived from the same civil defense siren recording as `nuke_siren.ogg`
(public domain, see above).

- Script: `tools/generate_sundial_siren.mjs`
- Processing: 20 s of the full wail, pitched down twice and layered against
  itself so the copies beat, with a fast tremolo and a synthesised two-tone
  square-wave klaxon underneath; soft-clipped, compressed, peak-limited and
  faded.

## `sundial_blast.ogg`

Derived from the same Red Library explosion recording as `nuke_blast.ogg`
(CC0 1.0, see above).

- Script: `tools/generate_sundial_blast.mjs`
- Processing: three copies slowed to 83%, 67% and 50% speed and staggered by
  up to 1.6 s (Gnomon, then Sundial, then the ground still rolling), mixed,
  given a long multi-tap echo tail, low-passed, bass-boosted, heavily
  compressed and peak-limited; 40 s with a 9 s fade.
