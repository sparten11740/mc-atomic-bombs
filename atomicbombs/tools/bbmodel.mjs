import { createHash } from "node:crypto";
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { BLOCK_TEXTURES_DIR, TOOLS_DIR } from "./paths.mjs";

// What the create_*_model.mjs scripts share: cubes as Blockbench saves them, embedded textures, the groups and the
// guard that keeps a model already edited in Blockbench from being overwritten. Every model borrows its file
// settings from fat_man.bbmodel.

let template = null;
/** fat_man.bbmodel, read the first time a model is built from it. */
function fatManTemplate() {
  template ??= JSON.parse(readFileSync(resolve(TOOLS_DIR, "fat_man.bbmodel"), "utf8"));
  return template;
}

/** The rotations a 16-sided slice is built from: two slabs at each, the only angles Minecraft models allow. */
export const SLAB_ANGLES = [0, 22.5, 45, -22.5];
/** Which two of a cube's axes (x 0, y 1, z 2) each face spans, along its u and its v. */
export const FACE_EXTENTS = { north: [0, 1], south: [0, 1], east: [2, 1], west: [2, 1], up: [0, 2], down: [0, 2] };

/** A coordinate rounded to 4 decimals, as the models store them. */
export const round = value => Math.round(value * 10000) / 10000;

/** Throws unless `target` is new or --force was given: once written, the model is edited in Blockbench. */
export function refuseToOverwrite(target) {
  if (existsSync(target) && !process.argv.includes("--force")) {
    throw new Error(`${target} exists and is edited in Blockbench; pass --force to rebuild it`);
  }
}

/**
 * UUIDs hashed from the model's name and a running count, laid out as RFC 9562 version 8 UUIDs: every rebuild hands
 * out the same ones in the same order, so rebuilding with --force does not rewrite every UUID in the file.
 */
function uuidSequence(modelName) {
  let count = 0;
  return () => {
    const hex = createHash("sha256").update(`${modelName}/${count++}`).digest("hex");
    const variant = ((parseInt(hex[16], 16) & 0x3) | 0x8).toString(16);
    const fields = [hex.slice(0, 8), hex.slice(8, 12), `8${hex.slice(13, 16)}`, `${variant}${hex.slice(17, 20)}`, hex.slice(20, 32)];
    return fields.join("-");
  };
}

/** The block textures (file names without .png) embedded as Blockbench saves them, and each one's index. */
export function embedTextures(names) {
  const textures = names.map((name, index) => ({
    ...fatManTemplate().textures[0],
    name: `${name}.png`,
    relative_path: `../src/main/resources/assets/atomicbombs/textures/block/${name}.png`,
    id: String(index),
    source: `data:image/png;base64,${readFileSync(resolve(BLOCK_TEXTURES_DIR, `${name}.png`)).toString("base64")}`,
  }));
  const tex = name => {
    const index = names.indexOf(name);
    if (index < 0) throw new Error(`no texture ${name}`);
    return index;
  };
  return { textures, tex };
}

/** A cube as Blockbench saves it, rotating about its centre unless given an origin. writeBbmodel gives it its UUID. */
export function cube(name, from, to, faces, { rotation = null, origin = null } = {}) {
  const center = from.map((value, axis) => (value + to[axis]) / 2);
  return {
    name, box_uv: false, render_order: "default", locked: false, export: true, scope: 0, allow_mirror_modeling: true,
    from: from.map(round), to: to.map(round), autouv: 0, color: 0,
    origin: (origin ?? center).map(round), ...(rotation ? { rotation } : {}),
    faces, type: "cube",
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
  const nextUuid = uuidSequence(name);
  const fileTextures = textures.map(texture => ({ ...texture, uuid: nextUuid() }));
  const members = Object.values(parts).map(cubes => cubes.map(member => ({ ...member, uuid: nextUuid() })));
  const groupTemplate = fatManTemplate().groups?.[0] ?? {};
  const groups = Object.keys(parts).map(group =>
    ({ ...groupTemplate, name: group, uuid: nextUuid(), origin, rotation: [0, 0, 0], isOpen: false }));
  const outliner = groups.map((group, index) =>
    ({ uuid: group.uuid, isOpen: false, children: members[index].map(member => member.uuid) }));
  const elements = members.flat();
  const model = {
    ...fatManTemplate(), name, model_identifier: name, elements, groups, outliner, textures: fileTextures,
  };
  writeFileSync(target, `${JSON.stringify(model, null, 2)}\n`);
  console.log(`Wrote ${target}: ${elements.length} cubes in ${groups.length} groups.`);
}
