import { fileURLToPath } from "node:url";
import { existsSync, mkdirSync, readdirSync, readFileSync, unlinkSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";

// Paths are relative to the mod's folder (the one holding src/ and tools/), wherever this is run from.
const MOD_ROOT = fileURLToPath(new URL("..", import.meta.url));

// Run from anywhere: node atomicbombs/tools/export_nuke_models.mjs
//
// tools/fat_man.bbmodel is the source of truth for the Fat Man. This script turns it into the block models
// Minecraft can load: the model is 2x2x4 blocks, so every cube is cut at the block boundaries and each block
// of the multiblock gets its own model holding only the geometry that lies inside it.
//
// Model space: the anchor block (segment 0, left, lower) is the unit cube x 0..16, y 0..16, z 0..16. "right"
// blocks sit at x 16..32, "upper" blocks at y 16..32 and segment s at z -16s .. -16s+16, so the nose points
// toward -z. A facing of north renders the model unrotated; the other facings rotate it about y.
//
// Groups with special meaning:
//   display  Countdown panels. For fuse values 1..10 an overlay model repeats these faces 0.05 px proud with
//            texture nuke_display_<n>, rendered fullbright.
//   lamp     Warning beacon lens. Overlays for odd fuse values enclose it with a lit, fullbright copy so the
//            beacon blinks once a second during the countdown.
//   lever_off / lever_on
//            The arming lever in its two positions. Neither is part of the base models; the "off" cubes
//            render while the fuse is 0 and the "on" cubes while it is counting down.
//   console  The lever's breaker box. Regular bomb only.
//   panel    The creative bomb's control panel, in the same place. Creative bomb only.
//
// Two blocks are exported from the one model: "nuke" (the regular Fat Man) and "creative_nuke", which swaps the
// casing textures for the pink creative skin and the lever for the panel. See VARIANTS.
//
// Rotated cubes may only rotate about one axis by a multiple of 22.5 deg within +-45 deg (Minecraft's limit).
// They are only cut along their rotation axis; across the other two axes they stay whole in the block that
// holds their centre and may reach into neighbouring blocks, which Minecraft allows up to 16 px.

const source = resolve(MOD_ROOT, "tools/fat_man.bbmodel");
const modelsDir = resolve(MOD_ROOT, "src/main/resources/assets/atomicbombs/models/block");
const texturesDir = resolve(MOD_ROOT, "src/main/resources/assets/atomicbombs/textures/block");
const blockstatesDir = resolve(MOD_ROOT, "src/main/resources/assets/atomicbombs/blockstates");

const VARIANTS = [
  { prefix: "nuke", exclude: new Set(["panel"]), textures: {} },
  {
    prefix: "creative_nuke",
    exclude: new Set(["console", "lever_off", "lever_on"]),
    textures: {
      body: "creative_nuke_body",
      body_seam: "creative_nuke_body_seam",
      body_seam_h: "creative_nuke_body_seam_h",
      hazard: "creative_nuke_hazard",
      trefoil: "creative_nuke_trefoil",
    },
  },
];

const TILE = 16;
const X_TILES = 2;
const Y_TILES = 2;
const SEGMENTS = 4;
const OVERLAY_OFFSET = 0.05;
const FULLBRIGHT = { block_light: 15, sky_light: 15 };
const DIRECTIONS = ["north", "east", "south", "west", "up", "down"];
const NORMALS = {
  north: [0, 0, -1], south: [0, 0, 1], east: [1, 0, 0], west: [-1, 0, 0], up: [0, 1, 0], down: [0, -1, 0],
};
// How Minecraft lays a face's texture over the block: which world axis runs along u and v and in which
// direction (mirrors the vanilla default-UV rules), used to slice UVs when a cube is cut.
const UV_AXES = {
  down: { u: ["x", 1], v: ["z", -1] },
  up: { u: ["x", 1], v: ["z", 1] },
  north: { u: ["x", -1], v: ["y", -1] },
  south: { u: ["x", 1], v: ["y", -1] },
  west: { u: ["z", 1], v: ["y", -1] },
  east: { u: ["z", -1], v: ["y", -1] },
};
const AXIS_INDEX = { x: 0, y: 1, z: 2 };
const LOW_FACE = ["west", "down", "north"];
const HIGH_FACE = ["east", "up", "south"];

const bbmodel = JSON.parse(readFileSync(source, "utf8"));
const warnings = [];
const round = value => Math.round(value * 10000) / 10000;

// --- textures -------------------------------------------------------------------------------------------
const textureKeys = new Map(); // bbmodel texture uuid / index -> model texture key ("body", "display", ...)
bbmodel.textures.forEach((texture, index) => {
  const key = texture.name.replace(/\.png$/, "").replace(/^nuke_/, "");
  textureKeys.set(texture.uuid, key);
  textureKeys.set(String(index), key);
  if (!existsSync(resolve(texturesDir, `nuke_${key}.png`))) {
    warnings.push(`texture nuke_${key}.png referenced by the model does not exist`);
  }
});
for (const variant of VARIANTS) {
  for (const file of Object.values(variant.textures)) {
    if (!existsSync(resolve(texturesDir, `${file}.png`))) warnings.push(`variant texture ${file}.png does not exist`);
  }
}
const textureLocation = (key, variant) => `atomicbombs:block/${variant.textures[key] ?? `nuke_${key}`}`;

// --- outliner: top-level group of every cube ------------------------------------------------------------
// Blockbench 5 keeps group data in `groups` and only the tree in `outliner`; older files inline the name.
const groupNames = new Map((bbmodel.groups ?? []).map(group => [group.uuid, group.name]));
const groupOf = new Map();
function walk(nodes, topGroup) {
  for (const node of nodes) {
    if (typeof node === "string") {
      groupOf.set(node, topGroup);
    } else {
      walk(node.children ?? [], topGroup ?? node.name ?? groupNames.get(node.uuid));
    }
  }
}
walk(bbmodel.outliner ?? [], undefined);

// --- cubes ----------------------------------------------------------------------------------------------
function parseElement(element) {
  const rotation = element.rotation ?? [0, 0, 0];
  const axes = ["x", "y", "z"].filter((_, index) => Math.abs(rotation[index]) > 1e-6);
  if (axes.length > 1) {
    throw new Error(`cube "${element.name}" rotates about more than one axis; Minecraft only allows one`);
  }
  let rot = null;
  if (axes.length === 1) {
    const angle = rotation[AXIS_INDEX[axes[0]]];
    if (![-45, -22.5, 22.5, 45].includes(angle)) {
      throw new Error(`cube "${element.name}" rotates by ${angle} deg; only +-22.5 and +-45 are allowed`);
    }
    rot = { axis: axes[0], angle, origin: [...element.origin] };
  }
  const faces = {};
  for (const direction of DIRECTIONS) {
    const face = element.faces?.[direction];
    if (!face || face.texture === false || face.texture === null || face.texture === undefined) continue;
    const key = textureKeys.get(String(face.texture));
    if (!key) throw new Error(`cube "${element.name}" face ${direction} uses an unknown texture`);
    faces[direction] = { uv: [...face.uv], texture: key, rotation: face.rotation ?? 0 };
  }
  return {
    name: element.name,
    group: groupOf.get(element.uuid),
    from: [...element.from],
    to: [...element.to],
    rot,
    faces,
    shade: element.shade !== false,
  };
}

// Viewport visibility is ignored on purpose: hiding the lever_on group in Blockbench to see the resting
// lever must not drop it from the export. Only the explicit "export" flag excludes a cube.
const cubes = bbmodel.elements
  .filter(element => element.type === "cube" && element.export !== false)
  .map(parseElement);
const LEVER_GROUPS = { lever_off: "off", lever_on: "on" };

// --- cutting --------------------------------------------------------------------------------------------
/** Re-maps the uv of a face when its cube is cut along `axis` from [o1,o2] down to [n1,n2]. */
function sliceUv(face, direction, axis, o1, o2, n1, n2) {
  const uv = [...face.uv];
  for (const [coordinate, [uvAxis, sign]] of Object.entries(UV_AXES[direction])) {
    if (uvAxis !== axis) continue;
    if (face.rotation) warnings.push(`uv rotation on a cut face is not supported (face ${direction})`);
    const [start, end] = coordinate === "u" ? [0, 2] : [1, 3];
    const c1 = uv[start];
    const c2 = uv[end];
    const length = o2 - o1;
    const at = p => c1 + (c2 - c1) * (sign > 0 ? (p - o1) / length : (o2 - p) / length);
    uv[start] = sign > 0 ? at(n1) : at(n2);
    uv[end] = sign > 0 ? at(n2) : at(n1);
  }
  return { ...face, uv };
}

/** Cuts a cube at `position` along `axis`, returning one or two cubes with cut faces removed and UVs sliced. */
function cutAt(cube, axis, position) {
  const index = AXIS_INDEX[axis];
  const lo = cube.from[index];
  const hi = cube.to[index];
  if (position <= lo + 1e-9 || position >= hi - 1e-9) return [cube];
  const make = (newLo, newHi, dropFace) => {
    const faces = {};
    for (const [direction, face] of Object.entries(cube.faces)) {
      if (direction === dropFace) continue;
      faces[direction] = sliceUv(face, direction, axis, lo, hi, newLo, newHi);
    }
    const from = [...cube.from];
    const to = [...cube.to];
    from[index] = newLo;
    to[index] = newHi;
    return { ...cube, from, to, faces };
  };
  return [make(lo, position, HIGH_FACE[index]), make(position, hi, LOW_FACE[index])];
}

function cutAlong(cube, axis, positions) {
  let pieces = [cube];
  for (const position of positions) {
    pieces = pieces.flatMap(piece => cutAt(piece, axis, position));
  }
  return pieces;
}

const X_CUTS = [16];
const Y_CUTS = [16];
const Z_CUTS = [0, -16, -32];

/** Index of the tile containing `value` along an axis whose tiles start at `origin` and run upward. */
const tileIndex = (value, origin) => Math.ceil((value - origin) / TILE) - 1;

/** Splits a cube into pieces, each tagged with the tile (right, upper, segment) that owns it. */
function distribute(cube) {
  let pieces = [cube];
  const cutAxes = cube.rot ? [cube.rot.axis] : ["x", "y", "z"];
  if (cutAxes.includes("x")) pieces = pieces.flatMap(piece => cutAlong(piece, "x", X_CUTS));
  if (cutAxes.includes("y")) pieces = pieces.flatMap(piece => cutAlong(piece, "y", Y_CUTS));
  if (cutAxes.includes("z")) pieces = pieces.flatMap(piece => cutAlong(piece, "z", Z_CUTS));
  return pieces.map(piece => {
    const center = piece.from.map((value, axis) => (value + piece.to[axis]) / 2);
    const right = Math.min(X_TILES - 1, Math.max(0, tileIndex(center[0], 0)));
    const upper = Math.min(Y_TILES - 1, Math.max(0, tileIndex(center[1], 0)));
    // Segments count toward -z: segment s spans z -16s .. -16s+16.
    const segment = Math.min(SEGMENTS - 1, Math.max(0, -tileIndex(center[2], 0)));
    return { piece, tile: { right: right === 1, upper: upper === 1, segment } };
  });
}

const tileOrigin = tile => [tile.right ? TILE : 0, tile.upper ? TILE : 0, -TILE * tile.segment];
const tileName = tile => `segment_${tile.segment}_${tile.right ? "right" : "left"}_${tile.upper ? "upper" : "lower"}`;

/** Converts a cube piece into a Minecraft model element positioned relative to its tile. */
function toElement(piece, tile, extra = {}) {
  const origin = tileOrigin(tile);
  const from = piece.from.map((value, axis) => round(value - origin[axis]));
  const to = piece.to.map((value, axis) => round(value - origin[axis]));
  for (const value of [...from, ...to]) {
    if (value < -16 || value > 32) {
      throw new Error(`cube "${piece.name}" reaches ${value} px from block ${tileName(tile)}; Minecraft allows -16..32`);
    }
  }
  const faces = Object.fromEntries(Object.entries(piece.faces).map(([direction, face]) => {
    const out = { uv: face.uv.map(round), texture: `#${face.texture}` };
    if (face.rotation) out.rotation = face.rotation;
    return [direction, out];
  }));
  const element = { from, to };
  if (piece.rot) {
    element.rotation = {
      origin: piece.rot.origin.map((value, axis) => round(value - origin[axis])),
      axis: piece.rot.axis,
      angle: piece.rot.angle,
    };
  }
  if (!piece.shade) element.shade = false;
  element.faces = faces;
  return { ...element, ...extra };
}

// --- helpers shared by both variants ----------------------------------------------------------------------
const allTiles = [];
for (let segment = 0; segment < SEGMENTS; segment++) {
  for (const right of [false, true]) {
    for (const upper of [false, true]) {
      allTiles.push({ segment, right, upper });
    }
  }
}
const keysOf = elements => new Set(elements.flatMap(element => Object.values(element.faces).map(face => face.texture.slice(1))));

/** Moves a one-sided piece outward along its face normal so an overlay never shares a plane with the base. */
function pushOutward(piece) {
  const directions = Object.keys(piece.faces);
  const normal = directions.length === 1 ? NORMALS[directions[0]] : [0, 0, 0];
  return {
    ...piece,
    from: piece.from.map((value, axis) => value + normal[axis] * OVERLAY_OFFSET),
    to: piece.to.map((value, axis) => value + normal[axis] * OVERLAY_OFFSET),
  };
}
/** Grows a piece by the overlay offset on every side so it fully encloses the base copy. */
function inflate(piece) {
  return {
    ...piece,
    from: piece.from.map(value => value - OVERLAY_OFFSET),
    to: piece.to.map(value => value + OVERLAY_OFFSET),
  };
}
const retexture = (piece, from, to) => ({
  ...piece,
  faces: Object.fromEntries(Object.entries(piece.faces).map(([direction, face]) =>
    [direction, { ...face, texture: face.texture === from ? to : face.texture }])),
});

mkdirSync(modelsDir, { recursive: true });
mkdirSync(blockstatesDir, { recursive: true });
for (const file of readdirSync(modelsDir)) {
  if (/^(creative_)?nuke_(segment|countdown|lever)_.*\.json$|^(creative_)?nuke_(inventory|flying)\.json$/.test(file)) {
    unlinkSync(resolve(modelsDir, file));
  }
}

function exportVariant(variant) {
  const { prefix } = variant;
  const include = cubes.filter(cube => !variant.exclude.has(cube.group));
  const textureMap = (keys, particle = "body") => Object.fromEntries([
    ["particle", textureLocation(particle, variant)],
    ...[...keys].sort().map(key => [key, textureLocation(key, variant)]),
  ]);
  const modelJson = (elements, keys, display) => `${JSON.stringify({
    parent: "minecraft:block/block",
    ambientocclusion: false,
    textures: textureMap(keys),
    ...(display ? { display } : {}),
    elements,
  }, null, 2)}\n`;

  // --- assemble ---------------------------------------------------------------------------------------------
  const baseElements = new Map(allTiles.map(tile => [tileName(tile), []]));
  const displayPieces = []; // { piece, tile }
  const lampPieces = [];
  const leverElements = { off: new Map(), on: new Map() }; // state -> tile name -> elements
  const usedTextures = new Set();
  for (const cube of include) {
    for (const { piece, tile } of distribute(cube)) {
      for (const face of Object.values(piece.faces)) usedTextures.add(face.texture);
      const leverState = LEVER_GROUPS[cube.group];
      if (leverState) {
        const perTile = leverElements[leverState];
        if (!perTile.has(tileName(tile))) perTile.set(tileName(tile), []);
        perTile.get(tileName(tile)).push(toElement(piece, tile));
        continue;
      }
      baseElements.get(tileName(tile)).push(toElement(piece, tile));
      if (cube.group === "display") displayPieces.push({ piece, tile });
      if (cube.group === "lamp") lampPieces.push({ piece, tile });
    }
  }

  for (const tile of allTiles) {
    const elements = baseElements.get(tileName(tile));
    writeFileSync(resolve(modelsDir, `${prefix}_${tileName(tile)}.json`), modelJson(elements, keysOf(elements)));
  }
  for (const [state, perTile] of Object.entries(leverElements)) {
    for (const [name, elements] of perTile) {
      writeFileSync(resolve(modelsDir, `${prefix}_lever_${state}_${name}.json`), modelJson(elements, keysOf(elements)));
    }
  }

  // --- countdown overlays -----------------------------------------------------------------------------------
  const overlayTiles = new Map(); // tile name -> tile
  for (let seconds = 1; seconds <= 10; seconds++) {
    const perTile = new Map();
    const add = (tile, element) => {
      const name = tileName(tile);
      if (!perTile.has(name)) perTile.set(name, []);
      perTile.get(name).push(element);
      overlayTiles.set(name, tile);
    };
    for (const { piece, tile } of displayPieces) {
      const lit = retexture(pushOutward(piece), "display", `display_${seconds}`);
      add(tile, toElement(lit, tile, { neoforge_data: FULLBRIGHT }));
    }
    if (seconds % 2 === 1) {
      for (const { piece, tile } of lampPieces) {
        const lit = retexture(inflate(piece), "lamp", "lamp_on");
        add(tile, toElement(lit, tile, { neoforge_data: FULLBRIGHT }));
      }
    }
    for (const [name, elements] of perTile) {
      writeFileSync(resolve(modelsDir, `${prefix}_countdown_${seconds}_${name}.json`), modelJson(elements, keysOf(elements)));
    }
  }

  // --- inventory model: the whole bomb shrunk into one block, lever at rest ----------------------------------
  const INVENTORY_SCALE = 0.4;
  const inventoryElements = include.filter(cube => cube.group !== "lever_on").map(cube => {
    const scale = value => [
      8 + (value[0] - 16) * INVENTORY_SCALE,
      8 + (value[1] - 16) * INVENTORY_SCALE,
      8 + (value[2] + 16) * INVENTORY_SCALE,
    ];
    const piece = { ...cube, from: scale(cube.from), to: scale(cube.to) };
    if (cube.rot) piece.rot = { ...cube.rot, origin: scale(cube.rot.origin) };
    return toElement(piece, { right: false, upper: false, segment: 0 });
  });
  writeFileSync(resolve(modelsDir, `${prefix}_inventory.json`), modelJson(inventoryElements, usedTextures, {
    gui: { rotation: [25, 225, 0], translation: [0, 0.25, 0], scale: [0.72, 0.72, 0.72] },
    ground: { translation: [0, 3, 0], scale: [0.3, 0.3, 0.3] },
    fixed: { rotation: [0, 180, 0], scale: [0.5, 0.5, 0.5] },
    firstperson_righthand: { rotation: [0, 225, 0], translation: [0, 2, 0], scale: [0.4, 0.4, 0.4] },
    thirdperson_righthand: { rotation: [75, 225, 0], translation: [0, 2, 0], scale: [0.35, 0.35, 0.35] },
  }));

  // --- flying model: the bomb in flight (fired from a cannon), half size, without its cradle -------------------
  // One model centred on the block, nose toward -z; FlyingNukeRenderer turns it along the flight path.
  const FLYING_SCALE = 0.5;
  const flyingElements = include.filter(cube => cube.group !== "lever_on" && cube.group !== "pedestal").map(cube => {
    const scale = value => [
      8 + (value[0] - 16) * FLYING_SCALE,
      8 + (value[1] - 17.5) * FLYING_SCALE,
      8 + (value[2] + 20.25) * FLYING_SCALE,
    ];
    const piece = { ...cube, from: scale(cube.from), to: scale(cube.to) };
    if (cube.rot) piece.rot = { ...cube.rot, origin: scale(cube.rot.origin) };
    return toElement(piece, { right: false, upper: false, segment: 0 });
  });
  writeFileSync(resolve(modelsDir, `${prefix}_flying.json`), modelJson(flyingElements, keysOf(flyingElements)));

  // --- blockstate -------------------------------------------------------------------------------------------
  const rotations = { north: 0, east: 90, south: 180, west: 270 };
  const multipart = [];
  for (const [facing, rotation] of Object.entries(rotations)) {
    const apply = model => ({ model: `atomicbombs:block/${model}`, ...(rotation ? { y: rotation } : {}) });
    for (const tile of allTiles) {
      const when = { facing, segment: String(tile.segment), right: String(tile.right), upper: String(tile.upper) };
      multipart.push({ when, apply: apply(`${prefix}_${tileName(tile)}`) });
      if (leverElements.off.has(tileName(tile))) {
        multipart.push({ when: { ...when, fuse: "0" }, apply: apply(`${prefix}_lever_off_${tileName(tile)}`) });
      }
      if (leverElements.on.has(tileName(tile))) {
        const counting = Array.from({ length: 10 }, (_, index) => index + 1).join("|");
        multipart.push({ when: { ...when, fuse: counting }, apply: apply(`${prefix}_lever_on_${tileName(tile)}`) });
      }
      if (!overlayTiles.has(tileName(tile))) continue;
      for (let seconds = 1; seconds <= 10; seconds++) {
        if (!existsSync(resolve(modelsDir, `${prefix}_countdown_${seconds}_${tileName(tile)}.json`))) continue;
        multipart.push({ when: { ...when, fuse: String(seconds) }, apply: apply(`${prefix}_countdown_${seconds}_${tileName(tile)}`) });
      }
    }
  }
  writeFileSync(resolve(blockstatesDir, `${prefix}.json`), `${JSON.stringify({ multipart }, null, 2)}\n`);

  const elementCount = [...baseElements.values()].reduce((sum, elements) => sum + elements.length, 0);
  console.log(`${prefix}: ${include.length} cubes as ${elementCount} elements across ${allTiles.length} block models, `
    + `${overlayTiles.size} tiles carry countdown overlays, ${leverElements.off.size} carry the lever, `
    + `${usedTextures.size} textures used.`);
}

for (const variant of VARIANTS) exportVariant(variant);
for (const warning of [...new Set(warnings)]) console.warn(`warning: ${warning}`);

// --- Fat Man Seeker -----------------------------------------------------------------------------------------
// The seeker is the regular bomb at a quarter size in a single block. Four models come out of it: with or without
// its cradle (the placed block sits on the cradle; the live seeker, bouncing or burrowing, is drawn without it),
// and with or without a drill on the nose (burrower mode).
//
// Groups left out of the bomb: console, lever_off, lever_on and panel. Everything else, display and lamp
// included, is drawn as at rest; "pedestal" is the cradle.
const SEEKER_SCALE = 0.25;
const SEEKER_EXCLUDE = new Set(["console", "lever_off", "lever_on", "panel"]);
const seekerPoint = value => [
  8 + (value[0] - 16) * SEEKER_SCALE,
  value[1] * SEEKER_SCALE,
  8 + (value[2] + 20.25) * SEEKER_SCALE,
];
const FACE_EXTENTS = {
  north: [0, 1], south: [0, 1], east: [2, 1], west: [2, 1], up: [0, 2], down: [0, 2],
};
/** A plain cube with one texture on every face, UVs sized to the face so nothing stretches. */
function seekerCube(from, to, texture, rot = null) {
  const faces = {};
  for (const [direction, [u, v]] of Object.entries(FACE_EXTENTS)) {
    faces[direction] = { uv: [0, 0, round(to[u] - from[u]), round(to[v] - from[v])], texture, rotation: 0 };
  }
  return { name: texture, group: "seeker", from, to, rot, faces, shade: true };
}
/**
 * The burrower's drill: four tapering octagonal stages (a square and a 45 degree square each) on the nose's
 * axis, reaching a few px beyond the block's north face. The drill texture's diagonal grooves read as a spiral.
 */
function seekerDrill() {
  const center = seekerPoint([16, 17.5, -48]);
  const stages = [[1.35, 1.1, -0.4], [1.0, -0.4, -1.5], [0.65, -1.5, -2.5], [0.3, -2.5, -3.4]];
  return stages.flatMap(([half, back, front]) => {
    const from = [center[0] - half, center[1] - half, front];
    const to = [center[0] + half, center[1] + half, back];
    const rot = { axis: "z", angle: 45, origin: [center[0], center[1], (front + back) / 2] };
    return [seekerCube(from, to, "seeker_drill"), seekerCube(from, to, "seeker_drill", rot)];
  });
}

function exportSeeker() {
  const location = key => `atomicbombs:block/${key.startsWith("seeker_") ? key : `nuke_${key}`}`;
  const modelName = (cradle, drill) => `nuke_seeker${cradle ? "" : "_bare"}${drill ? "_drill" : ""}`;
  for (const cradle of [true, false]) {
    for (const drill of [false, true]) {
      const body = cubes
        .filter(cube => !SEEKER_EXCLUDE.has(cube.group) && (cradle || cube.group !== "pedestal"))
        .map(cube => ({
          ...cube,
          from: seekerPoint(cube.from),
          to: seekerPoint(cube.to),
          rot: cube.rot ? { ...cube.rot, origin: seekerPoint(cube.rot.origin) } : null,
        }));
      const pieces = drill ? [...body, ...seekerDrill()] : body;
      const elements = pieces.map(piece => toElement(piece, { right: false, upper: false, segment: 0 }));
      const keys = new Set(elements.flatMap(element => Object.values(element.faces).map(face => face.texture.slice(1))));
      const model = {
        parent: "minecraft:block/block",
        ambientocclusion: false,
        textures: Object.fromEntries([["particle", location("body")], ...[...keys].sort().map(key => [key, location(key)])]),
        elements,
      };
      writeFileSync(resolve(modelsDir, `${modelName(cradle, drill)}.json`), `${JSON.stringify(model, null, 2)}\n`);
    }
  }

  const rotations = { north: 0, east: 90, south: 180, west: 270 };
  const variants = {};
  for (const [facing, rotation] of Object.entries(rotations)) {
    for (const cradle of [true, false]) {
      for (const mode of ["bouncer", "burrower"]) {
        variants[`cradle=${cradle},facing=${facing},mode=${mode}`] = {
          model: `atomicbombs:block/${modelName(cradle, mode === "burrower")}`,
          ...(rotation ? { y: rotation } : {}),
        };
      }
    }
  }
  writeFileSync(resolve(blockstatesDir, "nuke_seeker.json"), `${JSON.stringify({ variants }, null, 2)}\n`);
  console.log("nuke_seeker: 4 models (cradle / bare, with and without drill).");
}

exportSeeker();

// --- Sundial ---------------------------------------------------------------------------------------------------
// tools/sundial.bbmodel is the source of truth (create_sundial_model.mjs wrote the first version from the Fat Man).
// Its model space is true size, facing north: block (column c, layer l, segment s) of the 8x8x9 multiblock is
// x 16c..16c+16, y 16l..16l+16, z 112-16s..128-16s, the anchor being the back left block at the foot, and the
// device stands on a vertical axis at x 64, z 64. Block models may only reach -16..32 px, so it is written shrunk
// by SUNDIAL_SHRINK and SundialRenderer scales it back up: true = model / SUNDIAL_SHRINK + SUNDIAL_OFFSET. Keep
// both in step with SundialModels.
//
// Top-level groups: "ring_upper" and "ring_lower" are the rings that turn round the sphere when it is armed. Each
// is written as a model of its own, centred on the model block (on the axis, at the ring's middle height), with a
// "_lit" overlay of just its lamps, lit, drawn over it fullbright while they blink. The sphere, crown, hatch,
// detonator and placards are the hull, written apart as sundial_hull since Gnomon bursts it first; everything else
// is the device.
const SUNDIAL_SOURCE = resolve(MOD_ROOT, "tools/sundial.bbmodel");
const SUNDIAL_SHRINK = 0.25;
const SUNDIAL_OFFSET = [0, 16, 0];
const SUNDIAL_AXIS = [64, 64];
const SUNDIAL_RINGS = ["ring_upper", "ring_lower"];
// The groups that burst apart as Gnomon goes off: written as sundial_hull, which SundialRenderer stops drawing then.
const SUNDIAL_HULL = ["sphere", "crown", "hatch", "detonator", "placards"];
// Breaking and landing particles: the sphere's plating.
const SUNDIAL_PARTICLE = "sundial_plate";
// A countdown screen's face shows texture px u 1..15, v 2..14 of nuke_display, whose unlit "88" has its digits at
// these u and v (generate_nuke_textures.mjs); each sundial_digit_<n> texture draws its digit at the first one's.
const SUNDIAL_SCREEN_UV = [1, 2, 15, 14];
const SUNDIAL_DIGIT_CELLS = { tens: [1, 7], ones: [8, 14] };
const SUNDIAL_DIGIT_V = [3, 13];
// Where each sundial_digit_<n> texture draws its digit: the first place's cell.
const SUNDIAL_DIGIT_UV = [SUNDIAL_DIGIT_CELLS.tens[0], SUNDIAL_DIGIT_V[0], SUNDIAL_DIGIT_CELLS.tens[1], SUNDIAL_DIGIT_V[1]];
// How far a lit digit stands off its screen, in true px: Sundial is seen from far further away than a Fat Man.
const SUNDIAL_DIGIT_OFFSET = 0.25;

/**
 * A flat piece lit with one digit, over the given digit place of a screen and just proud of it: the screen's one face
 * says which way it looks, and UV_AXES which way its u and v run across the model.
 */
function digitOver(screen, [u0, u1], texture) {
  const [direction] = Object.keys(screen.faces);
  const { u: [uAxis, uSign], v: [vAxis, vSign] } = UV_AXES[direction];
  const normal = NORMALS[direction];
  const from = [...screen.from];
  const to = [...screen.to];
  // Where texture coordinate t of the screen's [t0, t1] lands along an axis, the axis running the given way.
  const along = (axis, sign, t, t0, t1) => {
    const index = AXIS_INDEX[axis];
    const share = (t - t0) / (t1 - t0);
    return sign > 0 ? screen.from[index] + share * (screen.to[index] - screen.from[index])
      : screen.to[index] - share * (screen.to[index] - screen.from[index]);
  };
  const [su0, sv0, su1, sv1] = SUNDIAL_SCREEN_UV;
  const us = [along(uAxis, uSign, u0, su0, su1), along(uAxis, uSign, u1, su0, su1)];
  const vs = [along(vAxis, vSign, SUNDIAL_DIGIT_V[0], sv0, sv1), along(vAxis, vSign, SUNDIAL_DIGIT_V[1], sv0, sv1)];
  from[AXIS_INDEX[uAxis]] = Math.min(...us);
  to[AXIS_INDEX[uAxis]] = Math.max(...us);
  from[AXIS_INDEX[vAxis]] = Math.min(...vs);
  to[AXIS_INDEX[vAxis]] = Math.max(...vs);
  // Flat, on the face's plane, moved off it so the digit never shares a plane with the screen.
  const normalIndex = normal.findIndex(value => value !== 0);
  const face = normal[normalIndex] > 0 ? screen.to : screen.from;
  const plane = face[normalIndex] + normal[normalIndex] * SUNDIAL_DIGIT_OFFSET;
  from[normalIndex] = plane;
  to[normalIndex] = plane;
  return {
    name: `${screen.name}_digit`,
    from,
    to,
    rot: null,
    shade: false,
    faces: { [direction]: { uv: SUNDIAL_DIGIT_UV, texture, rotation: 0 } },
  };
}

/** The cubes of a Blockbench model, each with its top-level group and its faces' texture keys. */
function loadModel(path) {
  const model = JSON.parse(readFileSync(path, "utf8"));
  const keys = new Map();
  model.textures.forEach((texture, index) => {
    const key = texture.name.replace(/\.png$/, "").replace(/^nuke_/, "");
    keys.set(texture.uuid, key);
    keys.set(String(index), key);
  });
  const names = new Map((model.groups ?? []).map(group => [group.uuid, group.name]));
  const topGroup = new Map();
  (function walkModel(nodes, top) {
    for (const node of nodes) {
      if (typeof node === "string") topGroup.set(node, top);
      else walkModel(node.children ?? [], top ?? node.name ?? names.get(node.uuid));
    }
  })(model.outliner ?? [], undefined);
  return model.elements.filter(element => element.type === "cube" && element.export !== false).map(element => {
    const rotation = element.rotation ?? [0, 0, 0];
    const axes = ["x", "y", "z"].filter((_, index) => Math.abs(rotation[index]) > 1e-6);
    if (axes.length > 1) throw new Error(`cube "${element.name}" rotates about more than one axis`);
    const faces = {};
    for (const direction of DIRECTIONS) {
      const face = element.faces?.[direction];
      if (!face || face.texture === false || face.texture === null || face.texture === undefined) continue;
      faces[direction] = { uv: [...face.uv], texture: keys.get(String(face.texture)), rotation: face.rotation ?? 0 };
    }
    return {
      name: element.name,
      group: topGroup.get(element.uuid),
      from: [...element.from],
      to: [...element.to],
      rot: axes.length ? { axis: axes[0], angle: rotation[AXIS_INDEX[axes[0]]], origin: [...element.origin] } : null,
      faces,
      shade: element.shade !== false,
    };
  });
}

function exportSundial() {
  const location = key => `atomicbombs:block/${key.startsWith("sundial_") ? key : `nuke_${key}`}`;
  const transform = (cube, map) => ({
    ...cube,
    from: map(cube.from),
    to: map(cube.to),
    rot: cube.rot ? { ...cube.rot, origin: map(cube.rot.origin) } : null,
  });
  const write = (name, pieces, display) => {
    const elements = pieces.map(piece => toElement(piece, { right: false, upper: false, segment: 0 }));
    const keys = [...new Set(elements.flatMap(element => Object.values(element.faces).map(face => face.texture.slice(1))))];
    for (const key of keys) {
      const file = location(key).replace("atomicbombs:block/", "");
      if (!existsSync(resolve(texturesDir, `${file}.png`))) warnings.push(`texture ${file}.png referenced by sundial does not exist`);
    }
    const model = {
      parent: "minecraft:block/block",
      ambientocclusion: false,
      textures: Object.fromEntries([["particle", location(SUNDIAL_PARTICLE)], ...keys.sort().map(key => [key, location(key)])]),
      ...(display ? { display } : {}),
      elements,
    };
    writeFileSync(resolve(modelsDir, `${name}.json`), `${JSON.stringify(model, null, 2)}\n`);
    return elements.length;
  };

  const all = loadModel(SUNDIAL_SOURCE);
  const bomb = all.filter(cube => !SUNDIAL_RINGS.includes(cube.group) && !SUNDIAL_HULL.includes(cube.group));
  const hull = all.filter(cube => SUNDIAL_HULL.includes(cube.group));
  const shrink = cube => transform(cube, point =>
    point.map((value, axis) => (value - SUNDIAL_OFFSET[axis]) * SUNDIAL_SHRINK));
  const count = write("sundial", bomb.map(shrink)) + write("sundial_hull", hull.map(shrink));

  // The countdown: for each digit place and digit, a model of that digit lit over every countdown_screen_* cube,
  // placed with the bomb and drawn fullbright by SundialRenderer while armed.
  const screens = bomb.filter(cube => cube.name.startsWith("countdown_screen"));
  if (screens.length === 0) warnings.push("sundial has no countdown_screen cubes");
  for (const [place, cell] of Object.entries(SUNDIAL_DIGIT_CELLS)) {
    for (let digit = 0; digit <= 9; digit++) {
      const pieces = screens.map(screen => shrink(digitOver(screen, cell, `sundial_digit_${digit}`)));
      write(`sundial_countdown_${place}_${digit}`, pieces);
    }
  }

  // Cubes centred on the model block: on the axis, at the middle of their height.
  const centred = cubes => {
    const middle = (Math.min(...cubes.map(cube => cube.from[1])) + Math.max(...cubes.map(cube => cube.to[1]))) / 2;
    const center = [SUNDIAL_AXIS[0], middle, SUNDIAL_AXIS[1]];
    return cubes.map(cube => transform(cube, point => point.map((value, axis) => 8 + (value - center[axis]) * SUNDIAL_SHRINK)));
  };
  for (const group of SUNDIAL_RINGS) {
    const pieces = centred(all.filter(cube => cube.group === group));
    const name = `sundial_${group}`;
    write(name, pieces);
    // Its lamps on their own, lit and just enclosing the dark ones, to draw fullbright over the ring.
    const lamps = pieces.filter(piece => Object.values(piece.faces).some(face => face.texture === "lamp"));
    write(`${name}_lit`, lamps.map(piece => inflate(retexture(piece, "lamp", "lamp_on"))));
  }

  // The item: the whole device shrunk to stand in one block.
  const inventoryScale = 16 / 144;
  write("sundial_inventory", all.map(cube => transform(cube, ([x, y, z]) =>
    [8 + (x - SUNDIAL_AXIS[0]) * inventoryScale, y * inventoryScale, 8 + (z - SUNDIAL_AXIS[1]) * inventoryScale])), {
    gui: { rotation: [25, 225, 0], translation: [0, 0, 0], scale: [0.95, 0.95, 0.95] },
    ground: { translation: [0, 3, 0], scale: [0.5, 0.5, 0.5] },
    fixed: { rotation: [0, 180, 0], scale: [0.9, 0.9, 0.9] },
    firstperson_righthand: { rotation: [0, 225, 0], translation: [0, 2, 0], scale: [0.6, 0.6, 0.6] },
    thirdperson_righthand: { rotation: [75, 225, 0], translation: [0, 2, 0], scale: [0.5, 0.5, 0.5] },
  });

  // Every block of the multiblock is invisible (SundialRenderer draws the bomb); this model only gives it particles.
  writeFileSync(resolve(modelsDir, "sundial_particle.json"),
    `${JSON.stringify({ textures: { particle: location(SUNDIAL_PARTICLE) } }, null, 2)}\n`);
  writeFileSync(resolve(blockstatesDir, "sundial.json"),
    `${JSON.stringify({ variants: { "": { model: "atomicbombs:block/sundial_particle" } } }, null, 2)}\n`);
  console.log(`sundial: ${bomb.length + hull.length} cubes as ${count} elements, the hull apart, ${SUNDIAL_RINGS.length} rings, `
    + "inventory and particle models.");
}

exportSundial();
for (const warning of [...new Set(warnings)]) console.warn(`warning: ${warning}`);
