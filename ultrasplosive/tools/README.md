# Asset tooling

Everything here runs with Node 20+ from any folder and, for audio, FFmpeg on `PATH`.

## Fat Man model

`fat_man.bbmodel` is the source of truth. Edit it in Blockbench, save, then export:

```sh
node ultrasplosive/tools/export_nuke_models.mjs
```

The exporter cuts every cube at the 16 px block boundaries of the 2x2x4 multiblock, writes one model per
block into `assets/ultrasplosive/models/block/nuke_segment_*.json`, the countdown overlays
(`nuke_countdown_<seconds>_*.json`), the inventory model, the flying model (the bomb in flight from a cannon,
without its cradle) and `blockstates/nuke.json`.

Model space: the anchor block is x 0..16, y 0..16, z 0..16; "right" blocks are at x 16..32, "upper" blocks at
y 16..32 and segment *s* at z -16s..-16s+16, so the nose points toward -z.

Rules the model has to follow (the exporter fails with a message otherwise):

- Cubes rotate about at most one axis, by ±22.5° or ±45°. Rotated cubes are only cut along their rotation
  axis and may overhang into neighbouring blocks by up to 16 px.
- Group names carry meaning: cubes in `display` get the lit countdown digits; cubes in `lamp` are beacon
  lenses that blink on odd seconds. Both render fullbright during the countdown. `lever_off` and
  `lever_on` are the arming lever's two positions, shown depending on the fuse. `console` (the lever's
  box) belongs to the regular bomb only, `panel` (the control screen) to the creative bomb only.
- Face UVs use the 16x16 project resolution. Faces that get cut have their UVs sliced proportionally.

The same model is exported twice: as `nuke` and as `creative_nuke`, the latter with the pink creative
textures swapped in (see `VARIANTS` in the exporter). `lever_on` and `panel` are hidden in Blockbench by
default so the resting bomb is what you see; hidden cubes are still exported.

## Fat Man Seeker model

`export_nuke_models.mjs` also writes the seeker's single-block models from the same `fat_man.bbmodel`: every cube
except the arming console, lever and panel, scaled to a quarter. There are four: on its cradle (`nuke_seeker`) or
without it (`_bare`, for the live seeker), each with or without the burrower's drill (`_drill`), which the script
adds to the nose. Edit the bomb in Blockbench and the seeker follows on the next export.

## Textures

`generate_nuke_textures.mjs` writes the 16x16 block textures (casing, seams, steel, trefoil, hazard stripes,
beacon lens, the ten countdown digit panels, the creative skin) and the GUI textures for the creative control
panel. The output is deterministic and seeded per texture, so regenerate freely; the textures are ordinary
PNGs and can also just be painted by hand.

## Audio

`generate_nuke_blast.mjs`, `generate_nuke_siren.mjs` and `generate_nuke_geiger.mjs` produce the sound clips;
`generate_nuke_ambience.mjs` synthesises the blast wind, the distant rumble and the tinnitus ring. See
`AUDIO_CREDITS.md` for the source recordings and licences.
