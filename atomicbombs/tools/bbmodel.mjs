import { fileURLToPath } from "node:url";
import { randomUUID } from "node:crypto";
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";

// What the create_*_model.mjs scripts share: cubes as Blockbench saves them, embedded textures, the groups and the
// guard that keeps a model already edited in Blockbench from being overwritten. Every model borrows its file
// settings from fat_man.bbmodel.

// Paths are relative to the mod's folder (the one holding src/ and tools/), wherever this is run from.
export const MOD_ROOT = fileURLToPath(new URL("..", import.meta.url));
const TEXTURES_DIR = resolve(MOD_ROOT, "src/main/resources/assets/atomicbombs/textures/block");
const TEMPLATE = JSON.parse(readFileSync(resolve(MOD_ROOT, "tools/fat_man.bbmodel"), "utf8"));

/** The rotations a 16-sided slice is built from: two slabs at each, the only angles Minecraft models allow. */
export const SLAB_ANGLES = [0, 22.5, 45, -22.5];
/** Which two of a cube's axes (x 0, y 1, z 2) each face spans, along its u and its v. */
export const FACE_EXTENTS = { north: [0, 1], south: [0, 1], east: [2, 1], west: [2, 1], up: [0, 2], down: [0, 2] };

export const round = value => Math.round(value * 10000) / 10000;

/** Throws unless `target` is new or --force was given: once written, the model is edited in Blockbench. */
export function refuseToOverwrite(target) {
  if (existsSync(target) && !process.argv.includes("--force")) {
    throw new Error(`${target} exists and is edited in Blockbench; pass --force to rebuild it`);
  }
}

/** The block textures (file names without .png) embedded as Blockbench saves them, and each one's index. */
export function embedTextures(names) {
  const textures = names.map((name, index) => ({
    ...TEMPLATE.textures[0],
    name: `${name}.png`,
    relative_path: `../src/main/resources/assets/atomicbombs/textures/block/${name}.png`,
    id: String(index),
    uuid: randomUUID(),
    source: `data:image/png;base64,${readFileSync(resolve(TEXTURES_DIR, `${name}.png`)).toString("base64")}`,
  }));
  const tex = name => {
    const index = names.indexOf(name);
    if (index < 0) throw new Error(`no texture ${name}`);
    return index;
  };
  return { textures, tex };
}

export function cube(name, from, to, faces, { rotation = null, origin = null } = {}) {
  const center = from.map((value, axis) => (value + to[axis]) / 2);
  return {
    name, box_uv: false, render_order: "default", locked: false, export: true, scope: 0, allow_mirror_modeling: true,
    from: from.map(round), to: to.map(round), autouv: 0, color: 0,
    origin: (origin ?? center).map(round), ...(rotation ? { rotation } : {}),
    faces, type: "cube", uuid: randomUUID(),
  };
}

/** A box's faces (or only the listed ones), each made by `face(width, height)` from the size it spans. */
export function boxFaces(from, to, face, only = null) {
  const faces = {};
  for (const [direction, [u, v]] of Object.entries(FACE_EXTENTS)) {
    if (only && !only.includes(direction)) continue;
    faces[direction] = face(to[u] - from[u], to[v] - from[v]);
  }
  return faces;
}

/** Writes the model: one top-level group per entry of `parts` (name to cubes), every group's pivot at `origin`. */
export function writeBbmodel(target, name, parts, textures, origin) {
  const groups = [];
  const outliner = [];
  const groupTemplate = TEMPLATE.groups?.[0] ?? {};
  for (const [group, members] of Object.entries(parts)) {
    const entry = { ...groupTemplate, name: group, uuid: randomUUID(), origin, rotation: [0, 0, 0], isOpen: false };
    groups.push(entry);
    outliner.push({ uuid: entry.uuid, isOpen: false, children: members.map(member => member.uuid) });
  }
  const elements = Object.values(parts).flat();
  const model = { ...TEMPLATE, name, model_identifier: name, elements, groups, outliner, textures };
  writeFileSync(target, `${JSON.stringify(model, null, 2)}\n`);
  console.log(`Wrote ${target}: ${elements.length} cubes in ${groups.length} groups.`);
}
