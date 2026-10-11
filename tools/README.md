# Asset tooling

Everything here runs from the project root with Node 20+ and, for audio, FFmpeg on `PATH`.

## Fat Man model

`fat_man.bbmodel` is the source of truth. Edit it in Blockbench, save, then export:

```sh
node tools/export_nuke_models.mjs
```

The exporter cuts every cube at the 16 px block boundaries of the 2x2x4 multiblock, writes one model per
block into `assets/ultrasplosive/models/block/nuke_segment_*.json`, the countdown overlays
(`nuke_countdown_<seconds>_*.json`), the inventory model and `blockstates/nuke.json`.

Model space: the anchor block is x 0..16, y 0..16, z 0..16; "right" blocks are at x 16..32, "upper" blocks at
y 16..32 and segment *s* at z -16s..-16s+16, so the nose points toward -z.

Rules the model has to follow (the exporter fails with a message otherwise):

- Cubes rotate about at most one axis, by ±22.5° or ±45°. Rotated cubes are only cut along their rotation
  axis and may overhang into neighbouring blocks by up to 16 px.
- Group names carry meaning: cubes in `display` get the lit countdown digits; the cube in `lamp` is the
  beacon lens that blinks on odd seconds. Both render fullbright during the countdown.
- Face UVs use the 16x16 project resolution. Faces that get cut have their UVs sliced proportionally.

## Textures

`generate_nuke_textures.mjs` writes the 16x16 block textures (casing, seams, steel, trefoil, hazard stripes,
beacon lens and the ten countdown digit panels). The output is deterministic, so regenerate freely; the
textures are ordinary PNGs and can also just be painted by hand.

## Audio

`generate_nuke_blast.mjs`, `generate_nuke_siren.mjs` and `generate_nuke_geiger.mjs` produce the sound clips;
see `AUDIO_CREDITS.md` for the source recordings and licences.
