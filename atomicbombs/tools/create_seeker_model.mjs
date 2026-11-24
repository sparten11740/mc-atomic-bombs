import { resolve } from "node:path";
import { SLAB_ANGLES, boxFaces, cube, embedTextures, refuseToOverwrite, round, writeBbmodel } from "./bbmodel.mjs";
import { TOOLS_DIR } from "./paths.mjs";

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
const target = resolve(TOOLS_DIR, "seeker.bbmodel");
refuseToOverwrite(target);

const AX = 8;
const AY = 4;
const { textures, tex } = embedTextures([
  "seeker_body", "seeker_nose", "nuke_seam", "nuke_hazard", "nuke_metal", "nuke_metal_dark", "nuke_lamp",
]);

// --- cubes ---------------------------------------------------------------------------------------------------------
/** A face showing the middle `width` x `height` px of a 16 px texture. */
function face(texture, width, height) {
  const w = Math.min(16, width);
  const h = Math.min(16, height);
  const uv = [(16 - w) / 2, (16 - h) / 2, (16 + w) / 2, (16 + h) / 2].map(round);
  return { uv, texture: tex(texture) };
}
/** A plain box, every face textured with the middle of `texture`. */
function box(name, from, to, texture, { rotation = null, origin = null } = {}) {
  return cube(name, from, to, boxFaces(from, to, (width, height) => face(texture, width, height)), { rotation, origin });
}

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

writeBbmodel(target, "seeker", { nose, tip, hull, tail, fins, cradle }, textures, [AX, AY, 8]);
