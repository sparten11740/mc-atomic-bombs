import { fileURLToPath } from "node:url";
import { randomUUID } from "node:crypto";
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";

// Paths are relative to the mod's folder (the one holding src/ and tools/), wherever this is run from.
const MOD_ROOT = fileURLToPath(new URL("..", import.meta.url));

// Run once from anywhere: node atomicbombs/tools/create_seeker_model.mjs [--force]
//
// Writes tools/seeker.bbmodel, the Blockbench source of the Fat Man Seeker: a small torpedo in naval grey with a red
// nose cone, a lens in its tip, black seam rings, a hazard-striped band, a dorsal strake and four tail fins set
// as an X, resting on two hazard-striped skids. Its round parts are 16-sided: eight slabs about the long axis, two at
// each of 0, 22.5, 45 and -22.5 deg, as Minecraft allows no other rotations.
//
// From then on seeker.bbmodel is the source of truth: edit it in Blockbench and run export_nuke_models.mjs. This
// script refuses to overwrite it unless given --force.
//
// Model space is the block itself in px, facing north: the nose points toward -z and the long axis runs at x 8,
// y 4, where SeekerBombRenderer pitches the live seeker. Groups: "cradle" (the skids) is left off the live seeker's
// models, and "tip" (the lens and its bezel) is left off the burrower's, whose drill takes its place.
const target = resolve(MOD_ROOT, "tools/seeker.bbmodel");
const template = JSON.parse(readFileSync(resolve(MOD_ROOT, "tools/fat_man.bbmodel"), "utf8"));
const texturesDir = resolve(MOD_ROOT, "src/main/resources/assets/atomicbombs/textures/block");
if (existsSync(target) && !process.argv.includes("--force")) {
  throw new Error(`${target} exists and is edited in Blockbench; pass --force to rebuild it`);
}

const AX = 8;
const AY = 4;
const TEXTURES = [
  "seeker_body", "seeker_nose", "nuke_seam", "nuke_hazard", "nuke_metal", "nuke_metal_dark", "nuke_lamp",
];

// --- textures, embedded as Blockbench saves them -------------------------------------------------------------------
const textures = TEXTURES.map((name, index) => ({
  ...template.textures[0],
  name: `${name}.png`,
  relative_path: `../src/main/resources/assets/atomicbombs/textures/block/${name}.png`,
  id: String(index),
  uuid: randomUUID(),
  source: `data:image/png;base64,${readFileSync(resolve(texturesDir, `${name}.png`)).toString("base64")}`,
}));
const tex = name => {
  const index = TEXTURES.indexOf(name);
  if (index < 0) throw new Error(`no texture ${name}`);
  return index;
};

// --- cubes ---------------------------------------------------------------------------------------------------------
const round = value => Math.round(value * 10000) / 10000;
function cube(name, from, to, faces, { rotation = null, origin = null } = {}) {
  const center = from.map((value, axis) => (value + to[axis]) / 2);
  return {
    name, box_uv: false, render_order: "default", locked: false, export: true, scope: 0, allow_mirror_modeling: true,
    from: from.map(round), to: to.map(round), autouv: 0, color: 0,
    origin: (origin ?? center).map(round), ...(rotation ? { rotation } : {}),
    faces, type: "cube", uuid: randomUUID(),
  };
}
/** A face showing the middle `width` x `height` px of a 16 px texture. */
function face(texture, width, height) {
  const w = Math.min(16, width);
  const h = Math.min(16, height);
  const uv = [(16 - w) / 2, (16 - h) / 2, (16 + w) / 2, (16 + h) / 2].map(round);
  return { uv, texture: tex(texture) };
}
/** A plain box, every face textured with the middle of `texture`. */
function box(name, from, to, texture, { rotation = null, origin = null } = {}) {
  const extents = { north: [0, 1], south: [0, 1], east: [2, 1], west: [2, 1], up: [0, 2], down: [0, 2] };
  const faces = {};
  for (const [direction, [u, v]] of Object.entries(extents)) {
    faces[direction] = face(texture, to[u] - from[u], to[v] - from[v]);
  }
  return cube(name, from, to, faces, { rotation, origin });
}
const SLAB_ANGLES = [0, 22.5, 45, -22.5];

/**
 * A 16-sided slice round the long axis from z0 to z1, its apothem `radius`. `front` and `back` cap its ends; the
 * eight overlapping slabs' caps are staggered by a hair so they never z-fight.
 */
function slice(name, radius, z0, z1, texture, { front = null, back = null } = {}) {
  const side = 2 * radius * Math.tan(Math.PI / 16);
  const length = z1 - z0;
  const cubes = [];
  SLAB_ANGLES.forEach((angle, slab) => {
    for (const upright of [false, true]) {
      const lift = (slab * 2 + (upright ? 1 : 0)) * 0.002;
      const faces = upright
        ? { up: face(texture, side, length), down: face(texture, side, length) }
        : { east: face(texture, length, side), west: face(texture, length, side) };
      if (front) faces.north = face(front, 16, 16);
      if (back) faces.south = face(back, 16, 16);
      const from = upright ? [AX - side / 2, AY - radius, z0 - lift] : [AX - radius, AY - side / 2, z0 - lift];
      const to = upright ? [AX + side / 2, AY + radius, z1 + lift] : [AX + radius, AY + side / 2, z1 + lift];
      cubes.push(cube(`${name}_${slab}${upright ? "y" : "x"}`, from, to, faces,
        angle ? { rotation: [0, 0, angle], origin: [AX, AY, 0] } : { origin: [AX, AY, 0] }));
    }
  });
  return cubes;
}

// --- the torpedo, nose to tail -------------------------------------------------------------------------------------
const BODY_RADIUS = 2.4;
const nose = [
  ...slice("nose_tip", 1.5, 1.4, 2.2, "seeker_nose", { front: "seeker_nose" }),
  ...slice("nose_base", 2.0, 2.2, 3.2, "seeker_nose", { front: "seeker_nose" }),
];
const tip = [
  ...slice("tip_bezel", 0.95, 0.9, 1.4, "nuke_metal", { front: "nuke_metal" }),
  box("tip_lens", [AX - 0.55, AY - 0.55, 0.6], [AX + 0.55, AY + 0.55, 0.9], "nuke_lamp"),
];
const hull = [
  ...slice("hull", BODY_RADIUS, 3.2, 13.0, "seeker_body", { front: "seeker_body", back: "seeker_body" }),
  // Two black seam rings and a hazard-striped band, standing just proud of the casing.
  ...slice("ring_front", BODY_RADIUS + 0.1, 5.3, 5.6, "nuke_seam"),
  ...slice("ring_back", BODY_RADIUS + 0.1, 10.3, 10.6, "nuke_seam"),
  ...slice("band", BODY_RADIUS + 0.05, 7.2, 8.3, "nuke_hazard"),
];
const tail = [
  ...slice("tail_cone", 1.9, 13.0, 14.2, "nuke_metal_dark", { back: "nuke_metal_dark" }),
  ...slice("tail_nozzle", 1.2, 14.2, 15.0, "nuke_metal", { back: "nuke_metal_dark" }),
];
// Four tail fins as an X (two plates across the axis, turned 45 deg either way) and a low strake along the back.
const fins = [
  ...[45, -45].map((angle, index) => box(`fin_${index}`, [AX - 0.15, AY - 4.6, 11.0], [AX + 0.15, AY + 4.6, 14.6],
    "nuke_metal_dark", { rotation: [0, 0, angle], origin: [AX, AY, 12.8] })),
  box("strake", [AX - 0.15, AY + 2.2, 6.0], [AX + 0.15, AY + 3.0, 9.0], "nuke_metal_dark"),
];
const cradle = [4.6, 9.6].map((z, index) =>
  box(`skid_${index}`, [AX - 1.8, 0, z], [AX + 1.8, AY - BODY_RADIUS + 0.1, z + 1.1], "nuke_hazard"));

// --- groups ----------------------------------------------------------------------------------------------------
const groups = [];
const outliner = [];
const groupTemplate = template.groups?.[0] ?? {};
const parts = { nose, tip, hull, tail, fins, cradle };
for (const [name, members] of Object.entries(parts)) {
  const group = { ...groupTemplate, name, uuid: randomUUID(), origin: [AX, AY, 8], rotation: [0, 0, 0], isOpen: false };
  groups.push(group);
  outliner.push({ uuid: group.uuid, isOpen: false, children: members.map(member => member.uuid) });
}
const elements = Object.values(parts).flat();

const model = { ...template, name: "seeker", model_identifier: "seeker", elements, groups, outliner, textures };
writeFileSync(target, `${JSON.stringify(model, null, 2)}\n`);
console.log(`Wrote ${target}: ${elements.length} cubes in ${groups.length} groups.`);
