import { fileURLToPath } from "node:url";
import { randomUUID } from "node:crypto";
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";

// Paths are relative to the mod's folder (the one holding src/ and tools/), wherever this is run from.
const MOD_ROOT = fileURLToPath(new URL("..", import.meta.url));

// Run once from anywhere: node atomicbombs/tools/create_sundial_model.mjs [--force]
//
// Writes tools/sundial.bbmodel, the Blockbench source of the Sundial: a great steel sphere held in a frame, after
// the "final bomb" of popular illustration. Two catwalks with railings ring it, four columns with knee braces carry
// the upper one, and short legs take the sphere's weight. Two bands hug the sphere above and below the catwalks:
// those are the rings that turn when it is armed, each with four warning lamps. Cable sockets crowd its crown
// round a hatch with a handwheel and a lamp, a detonator housing hangs under it, and stencilled trefoil placards are
// bolted all round it. A countdown display is strapped to the outside of the front and back columns at eye height.
// The frame, legs and railings are in worn safety yellow, the catwalk edges striped, and two yellow bands are painted
// round the sphere.
//
// Every round part is built from 16-sided slices: eight slabs, two at each of 0, 22.5, 45 and -22.5 deg about the
// vertical axis, which is all the rotation Minecraft models allow. The sphere is such slices 4 px tall round its
// middle and 2 px toward the poles, where it curves fastest.
//
// From then on sundial.bbmodel is the source of truth: edit it in Blockbench and run export_nuke_models.mjs. This
// script refuses to overwrite it unless given --force.
//
// Model space is true size in px, facing north: block (column c, layer l, segment s) of the 8x8x9 multiblock is
// x 16c..16c+16, y 16l..16l+16, z 112-16s..128-16s, the anchor being the back left block at the foot. The axis is
// vertical at x 64, z 64. The groups "ring_upper" and "ring_lower" are exported as models of their own.
const target = resolve(MOD_ROOT, "tools/sundial.bbmodel");
const template = JSON.parse(readFileSync(resolve(MOD_ROOT, "tools/fat_man.bbmodel"), "utf8"));
const texturesDir = resolve(MOD_ROOT, "src/main/resources/assets/atomicbombs/textures/block");
if (existsSync(target) && !process.argv.includes("--force")) {
  throw new Error(`${target} exists and is edited in Blockbench; pass --force to rebuild it`);
}

const AX = 64;
const AZ = 64;
const SPHERE_RADIUS = 48;
const SPHERE_Y = 76;
const TEXTURES = ["sundial_plate", "sundial_plate_seam", "sundial_band", "sundial_hazard", "sundial_yellow",
  "sundial_placard_trefoil", "sundial_ring", "sundial_pipe", "sundial_cable", "nuke_panel", "nuke_metal",
  "nuke_metal_dark", "nuke_lamp", "nuke_display"];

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
/**
 * A face showing `width` x `height` px of a 16 px texture, centred across and, going down, starting `v0` px from
 * the bottom, so stacked slices of one surface continue the texture instead of repeating its bottom rows.
 */
function face(texture, width, height, v0 = 0) {
  const w = Math.min(16, width);
  const h = Math.min(16, height);
  const bottom = 16 - (v0 % 16);
  const top = Math.max(0, bottom - h);
  return { uv: [round((16 - w) / 2), round(top), round((16 + w) / 2), round(top + Math.min(h, bottom))], texture: tex(texture) };
}
const SLAB_ANGLES = [0, 22.5, 45, -22.5];

/**
 * A 16-sided slice round the axis from y0 to y1 (at most 16 px). `top` and `bottom` cap it; the eight overlapping
 * slabs' caps are staggered by a hair so they never z-fight.
 */
function slice(name, radius, y0, y1, texture, { top = null, bottom = null } = {}) {
  const side = 2 * radius * Math.tan(Math.PI / 16);
  const height = y1 - y0;
  const cubes = [];
  SLAB_ANGLES.forEach((angle, slab) => {
    for (const across of [false, true]) {
      const lift = (slab * 2 + (across ? 1 : 0)) * 0.002;
      const faces = across
        ? { north: face(texture, side, height, y0), south: face(texture, side, height, y0) }
        : { east: face(texture, side, height, y0), west: face(texture, side, height, y0) };
      if (top) faces.up = face(top, 16, 16);
      if (bottom) faces.down = face(bottom, 16, 16);
      const from = across ? [AX - side / 2, y0 - lift, AZ - radius] : [AX - radius, y0 - lift, AZ - side / 2];
      const to = across ? [AX + side / 2, y1 + lift, AZ + radius] : [AX + radius, y1 + lift, AZ + side / 2];
      cubes.push(cube(`${name}_${slab}${across ? "z" : "x"}`, from, to, faces,
        angle ? { rotation: [0, angle, 0], origin: [AX, 0, AZ] } : { origin: [AX, 0, AZ] }));
    }
  });
  return cubes;
}

/** A 16-sided prism, cut into slices of at most 16 px so textures tile; capped at the ends asked for. */
function prism(name, radius, y0, y1, texture, { top = null, bottom = null } = {}) {
  const cubes = [];
  for (let y = y0; y < y1; y += 16) {
    const end = Math.min(y1, y + 16);
    cubes.push(...slice(`${name}_${y}`, radius, y, end, texture,
      { top: end === y1 ? top : null, bottom: y === y0 ? bottom : null }));
  }
  return cubes;
}

/**
 * Sixteen copies of a part round the axis: given at the east point, copied to the west, north and south points,
 * and each of those four turned by every slab angle.
 */
function aroundAxis(name, [x0, y0, z0], [x1, y1, z1], texture) {
  const quarters = [
    [[x0, y0, z0], [x1, y1, z1]],
    [[2 * AX - x1, y0, z0], [2 * AX - x0, y1, z1]],
    [[AX + (z0 - AZ), y0, AZ - (x1 - AX)], [AX + (z1 - AZ), y1, AZ - (x0 - AX)]],
    [[AX + (z0 - AZ), y0, AZ + (x0 - AX)], [AX + (z1 - AZ), y1, AZ + (x1 - AX)]],
  ];
  const cubes = [];
  SLAB_ANGLES.forEach((angle, slab) => {
    quarters.forEach(([from, to], quarter) => {
      cubes.push(box(`${name}_${slab}_${quarter}`, from, to, texture,
        angle ? { rotation: [0, angle, 0], origin: [AX, 0, AZ] } : { origin: [AX, 0, AZ] }));
    });
  });
  return cubes;
}

/** A plain box, every face (or the listed faces) textured with the middle of `texture`. */
function box(name, from, to, texture, { only = null, rotation = null, origin = null } = {}) {
  const extents = { north: [0, 1], south: [0, 1], east: [2, 1], west: [2, 1], up: [0, 2], down: [0, 2] };
  const faces = {};
  for (const [direction, [u, v]] of Object.entries(extents)) {
    if (only && !only.includes(direction)) continue;
    faces[direction] = face(texture, to[u] - from[u], to[v] - from[v]);
  }
  return cube(name, from, to, faces, { rotation, origin });
}

const sphereRadiusAt = y => Math.sqrt(Math.max(0, SPHERE_RADIUS * SPHERE_RADIUS - (y - SPHERE_Y) * (y - SPHERE_Y)));

// --- the sphere ------------------------------------------------------------------------------------------------
const sphere = [];
/** How tall the slice starting at y is: 2 px below the lower ring and above the upper one, 4 px between. */
const sliceHeight = y => (y < 44 || y >= 108 ? 2 : 4);
/** The sphere's slices painted yellow, by their bottom y. */
const PAINTED_SLICES = [64, 96];
for (let y = SPHERE_Y - SPHERE_RADIUS; y < SPHERE_Y + SPHERE_RADIUS; y += sliceHeight(y)) {
  const height = sliceHeight(y);
  const radius = sphereRadiusAt(y + height / 2);
  if (radius < 4) continue;
  const below = sphereRadiusAt(y - sliceHeight(y - 1) / 2);
  const above = sphereRadiusAt(y + height + sliceHeight(y + height) / 2);
  // Two painted yellow bands, and a welded seam every 16 px of latitude; the caps show wherever the next slice is
  // narrower.
  const texture = PAINTED_SLICES.includes(y) ? "sundial_yellow"
    : (y - (SPHERE_Y - SPHERE_RADIUS)) % 16 === 0 ? "sundial_plate_seam" : "sundial_plate";
  sphere.push(...slice(`sphere_${y}`, radius, y, y + height, texture, {
    top: above < radius ? "sundial_plate" : null,
    bottom: below < radius ? "sundial_plate" : null,
  }));
}

// --- the rings that turn when armed, with their lamps ------------------------------------------------------------
const RING_RADIUS = 42;
/**
 * Four warning lamps on a ring's face, a quarter turn apart, half way up it: at the four cardinal points, or turned
 * 45 deg onto the diagonals, so the two rings' lamps stagger. Only the lamps light up while the countdown runs, and
 * few enough of them that the eye can follow the ring turning.
 */
function ringLamps(name, y0, y1, diagonal) {
  const middle = (y0 + y1) / 2;
  const rotation = diagonal ? { rotation: [0, 45, 0], origin: [AX, 0, AZ] } : { origin: [AX, 0, AZ] };
  return [[1, 0], [-1, 0], [0, 1], [0, -1]].map(([dx, dz], index) => {
    const out = [AX + dx * RING_RADIUS, AZ + dz * RING_RADIUS];
    const reach = [AX + dx * (RING_RADIUS + 1.5), AZ + dz * (RING_RADIUS + 1.5)];
    const from = [Math.min(out[0], reach[0]) - (dz ? 1.5 : 0), middle - 1.5, Math.min(out[1], reach[1]) - (dx ? 1.5 : 0)];
    const to = [Math.max(out[0], reach[0]) + (dz ? 1.5 : 0), middle + 1.5, Math.max(out[1], reach[1]) + (dx ? 1.5 : 0)];
    return box(`${name}_lamp_${index}`, from, to, "nuke_lamp", rotation);
  });
}
const ringUpper = [
  ...slice("ring_upper", RING_RADIUS, 100, 108, "sundial_ring", { top: "sundial_band", bottom: "sundial_band" }),
  ...ringLamps("ring_upper", 100, 108, true),
];
const ringLower = [
  ...slice("ring_lower", RING_RADIUS, 44, 50, "sundial_ring", { top: "sundial_band", bottom: "sundial_band" }),
  ...ringLamps("ring_lower", 44, 50, false),
];

// --- catwalks with railings ------------------------------------------------------------------------------------
function catwalk(name, radius, deckY, railHeight) {
  // The posts stand at the railing's corners, where its straight runs meet, leaving the middle of every side clear
  // (the sphere's faces, and what is mounted on them, sit square behind those middles).
  const corner = (radius - 1.5) / Math.cos(Math.PI / 16);
  const posts = Array.from({ length: 16 }, (_, index) => {
    const angle = (index + 0.5) * Math.PI / 8;
    const x = AX + corner * Math.cos(angle);
    const z = AZ + corner * Math.sin(angle);
    return box(`${name}_post_${index}`, [x - 0.5, deckY, z - 0.5], [x + 0.5, deckY + railHeight, z + 0.5],
      "sundial_yellow");
  });
  return [
    ...slice(`${name}_deck`, radius, deckY - 2, deckY, "sundial_hazard", { top: "nuke_metal", bottom: "sundial_band" }),
    ...posts,
    ...aroundAxis(`${name}_rail`, [AX + radius - 2, deckY + railHeight - 1, AZ - radius * Math.tan(Math.PI / 16)],
      [AX + radius - 1, deckY + railHeight, AZ + radius * Math.tan(Math.PI / 16)], "sundial_yellow"),
  ];
}
const catwalks = [...catwalk("catwalk_mid", 60, 72, 10), ...catwalk("catwalk_low", 54, 36, 7)];

// --- the frame -------------------------------------------------------------------------------------------------
const frame = [];
const COLUMN_RADIUS = 56;
for (const [index, [dx, dz]] of [[1, 0], [-1, 0], [0, 1], [0, -1]].entries()) {
  const cx = AX + dx * COLUMN_RADIUS;
  const cz = AZ + dz * COLUMN_RADIUS;
  frame.push(box(`column_${index}`, [cx - 3, 0, cz - 3], [cx + 3, 70, cz + 3], "sundial_yellow"));
  frame.push(box(`column_foot_${index}`, [cx - 5, 0, cz - 5], [cx + 5, 3, cz + 5], "sundial_hazard"));
  // A knee brace from the column into the deck's underside, leaning in toward the sphere.
  const axis = dx !== 0 ? "z" : "x";
  const lean = (dx !== 0 ? -dx : dz) * 45;
  const braceCenter = [cx - dx * 8, 58, cz - dz * 8];
  frame.push(box(`brace_${index}`, [braceCenter[0] - 1.5, 50, braceCenter[2] - 1.5], [braceCenter[0] + 1.5, 66, braceCenter[2] + 1.5],
    "nuke_metal_dark", { rotation: axis === "z" ? [0, 0, lean] : [lean, 0, 0], origin: braceCenter }));
}
// Short legs under the sphere, on the diagonals.
for (const [index, [dx, dz]] of [[1, 1], [1, -1], [-1, 1], [-1, -1]].entries()) {
  const cx = AX + dx * 16;
  const cz = AZ + dz * 16;
  frame.push(box(`leg_${index}`, [cx - 2.5, 0, cz - 2.5], [cx + 2.5, 34, cz + 2.5], "sundial_yellow"));
  frame.push(box(`leg_foot_${index}`, [cx - 4, 0, cz - 4], [cx + 4, 2, cz + 4], "sundial_hazard"));
}

// --- the crown: cable sockets with the cut ends of their cables ----------------------------------------------------
const crown = [];
for (const [index, [dx, dz]] of [[1, 0], [-1, 0], [0, 1], [0, -1], [0.7, 0.7], [-0.7, 0.7], [0.7, -0.7], [-0.7, -0.7]].entries()) {
  const cx = AX + dx * 20;
  const cz = AZ + dz * 20;
  crown.push(box(`socket_${index}`, [cx - 3, 116, cz - 3], [cx + 3, 124, cz + 3], "nuke_metal_dark"));
  crown.push(box(`socket_cap_${index}`, [cx - 2, 124, cz - 2], [cx + 2, 126, cz + 2], index % 3 === 0 ? "nuke_lamp" : "sundial_yellow"));
  crown.push(box(`cable_${index}`, [cx - 1, 126, cz - 1], [cx + 1, 126 + 4 + (index % 3) * 3, cz + 1], "sundial_cable"));
}

// --- the hatch on the pole, inside the crown, and the detonator housing hanging under the sphere --------------------
const hatch = [
  ...slice("hatch_collar", 12, 122, 124.5, "nuke_metal_dark", { top: "nuke_metal" }),
  ...slice("hatch_plate", 8, 124.5, 126, "sundial_band", { top: "nuke_metal_dark" }),
  box("hatch_wheel_x", [AX - 5, 126, AZ - 0.75], [AX + 5, 127, AZ + 0.75], "sundial_yellow"),
  box("hatch_wheel_z", [AX - 0.75, 126, AZ - 5], [AX + 0.75, 127, AZ + 5], "sundial_yellow"),
  box("hatch_lamp", [AX - 1.5, 127, AZ - 1.5], [AX + 1.5, 129.5, AZ + 1.5], "nuke_lamp"),
];
const detonator = [
  ...slice("detonator_housing", 8, 23, 29, "nuke_metal_dark", { bottom: "sundial_band" }),
  ...slice("detonator_band", 8.5, 25, 26.5, "sundial_yellow"),
  ...slice("detonator_nozzle", 3.5, 19, 23, "sundial_pipe", { bottom: "nuke_metal_dark" }),
];

// --- the countdown: a display strapped to the outside of the front and back columns, at eye height ----------------
/**
 * One display, built on the front (north) column and mirrored onto the back one: a housing under a yellow hood with
 * two lamps, a hazard stripe, and the screen, which shows the unlit "88" of nuke_display. While armed, SundialRenderer
 * lays the lit digits over every cube named countdown_screen_* (see export_nuke_models.mjs), so a screen may be moved
 * but must keep its name and its face's UV of 1..15 x 2..14.
 */
function countdownPanel(side) {
  const front = AZ - COLUMN_RADIUS - 3; // the front column's outer face
  const mirror = ([x0, y0, z0], [x1, y1, z1]) => side === "north"
    ? [[x0, y0, z0], [x1, y1, z1]] : [[x0, y0, 2 * AZ - z1], [x1, y1, 2 * AZ - z0]];
  const part = (name, from, to, texture, options) => box(`${name}_${side}`, ...mirror(from, to), texture, options);
  const [screenFrom, screenTo] = mirror([AX - 10.5, 41, front - 4.25], [AX + 10.5, 59, front - 4]);
  return [
    part("countdown_housing", [AX - 12, 38, front - 4], [AX + 12, 60, front], "nuke_metal_dark"),
    part("countdown_hood", [AX - 13, 60, front - 5], [AX + 13, 61.5, front], "sundial_yellow"),
    part("countdown_lamp_left", [AX - 11.5, 61.5, front - 3.5], [AX - 9, 63.5, front - 1], "nuke_lamp"),
    part("countdown_lamp_right", [AX + 9, 61.5, front - 3.5], [AX + 11.5, 63.5, front - 1], "nuke_lamp"),
    part("countdown_strap_low", [AX - 3.5, 43, front], [AX + 3.5, 45, front + 6.5], "sundial_band"),
    part("countdown_strap_high", [AX - 3.5, 53, front], [AX + 3.5, 55, front + 6.5], "sundial_band"),
    part("countdown_stripe", [AX - 12, 38, front - 4.25], [AX + 12, 40.5, front - 4], "sundial_hazard", { only: [side] }),
    cube(`countdown_screen_${side}`, screenFrom, screenTo,
      { [side]: { uv: [1, 2, 15, 14], texture: tex("nuke_display") } }),
  ];
}
const countdown = [...countdownPanel("north"), ...countdownPanel("south")];

// --- the firing console on the middle catwalk, and the placards round the sphere ----------------------------------
// A low desk backed against the sphere at the front, under the railing's top bar and the placard above, so nothing
// stands in front of its screen; a keyboard ledge with two buttons sticks out below it.
const SPHERE_FRONT = AZ - SPHERE_RADIUS;
const console_ = [
  box("console_body", [AX - 8, 72, SPHERE_FRONT - 7], [AX + 8, 79, SPHERE_FRONT + 1], "nuke_metal_dark"),
  box("console_screen", [AX - 6, 74.5, SPHERE_FRONT - 7.25], [AX + 6, 78.5, SPHERE_FRONT - 7], "nuke_panel", { only: ["north"] }),
  box("console_ledge", [AX - 7, 73, SPHERE_FRONT - 9.5], [AX + 7, 74, SPHERE_FRONT - 7], "nuke_metal"),
  box("console_button_left", [AX - 5.5, 74, SPHERE_FRONT - 9], [AX - 3.5, 74.75, SPHERE_FRONT - 7.5], "nuke_lamp"),
  box("console_button_right", [AX + 3.5, 74, SPHERE_FRONT - 9], [AX + 5.5, 74.75, SPHERE_FRONT - 7.5], "sundial_yellow"),
];
/**
 * Trefoil placards bolted round the sphere at a height: one on each of its eight flat faces there (the four
 * cardinal ones, and the four turned 45 deg), facing outward.
 */
function placardRing(name, y) {
  const r = Math.max(sphereRadiusAt(y), sphereRadiusAt(y + 12)) + 0.5;
  const half = 6;
  const sides = {
    north: [[AX - half, y, AZ - r - 0.5], [AX + half, y + 12, AZ - r]],
    south: [[AX - half, y, AZ + r], [AX + half, y + 12, AZ + r + 0.5]],
    east: [[AX + r, y, AZ - half], [AX + r + 0.5, y + 12, AZ + half]],
    west: [[AX - r - 0.5, y, AZ - half], [AX - r, y + 12, AZ + half]],
  };
  const cubes = [];
  for (const angle of [0, 45]) {
    for (const [facing, [from, to]] of Object.entries(sides)) {
      cubes.push(cube(`${name}_${facing}_${angle}`, from, to,
        { [facing]: { uv: [0, 0, 16, 16], texture: tex("sundial_placard_trefoil") } },
        angle ? { rotation: [0, angle, 0], origin: [AX, 0, AZ] } : { origin: [AX, 0, AZ] }));
    }
  }
  return cubes;
}
const placards = [...placardRing("placard_middle", 82), ...placardRing("placard_low", 51)];

// --- groups ----------------------------------------------------------------------------------------------------
const groups = [];
const outliner = [];
const groupTemplate = template.groups?.[0] ?? {};
const parts = {
  sphere, catwalks, frame, crown, hatch, detonator, console: console_, placards, countdown,
  ring_upper: ringUpper, ring_lower: ringLower,
};
for (const [name, members] of Object.entries(parts)) {
  const group = { ...groupTemplate, name, uuid: randomUUID(), origin: [0, 0, 0], rotation: [0, 0, 0], isOpen: false };
  groups.push(group);
  outliner.push({ uuid: group.uuid, isOpen: false, children: members.map(member => member.uuid) });
}
const elements = Object.values(parts).flat();

const model = { ...template, name: "sundial", model_identifier: "sundial", elements, groups, outliner, textures };
writeFileSync(target, `${JSON.stringify(model, null, 2)}\n`);
console.log(`Wrote ${target}: ${elements.length} cubes in ${groups.length} groups.`);
