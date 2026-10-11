# Audio credits

`src/main/resources/assets/ultrasplosive/sounds/nuke_blast.ogg` is adapted from
[Explosion-LS100155.ogg](https://commons.wikimedia.org/wiki/File:Explosion-LS100155.ogg),
a real explosion recorded by Wikimedia Commons user Fg2 at the Nikko Toshogu
Spring Festival. The author released the recording into the **public domain**
(PD-self). The original file is preserved at `tools/audio/explosion-LS100155.ogg`
(SHA-256: `d61096c83e7d63867e9f26f8d1a5e029bdda00e60a333d07b0fd1ca2093dc71e`).

The in-game file is down-pitched, bass-boosted, compressed, peak-limited,
and given a short echo tail.
Regenerate it using `node tools/generate_nuke_blast.mjs` with FFmpeg available
in `PATH` (or set `FFMPEG_PATH`). The public-domain status of this recording is
independent of the mod's code license.

`nuke_siren.ogg` and `nuke_geiger.ogg` are synthesized from scratch by
`tools/generate_nuke_siren.mjs` and `tools/generate_nuke_geiger.mjs`; they use no
third-party recordings.
