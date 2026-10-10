import { existsSync, mkdirSync, readFileSync, unlinkSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";

// Run from the project root: node tools/generate_nuke_models.mjs
const root = resolve("src/main/resources/assets/ultrasplosive/models/block");
const textures = {
  body: "ultrasplosive:block/nuke_body",
  shadow: "ultrasplosive:block/nuke_shadow",
  metal: "ultrasplosive:block/nuke_metal",
  label: "ultrasplosive:block/nuke_label",
  display: "ultrasplosive:block/nuke_display",
  led: "ultrasplosive:block/nuke_led",
};
const faces = texture => Object.fromEntries(
  ["north", "east", "south", "west", "up", "down"].map(face => [face, { texture }])
);
const element = (from, to, texture, shade = true) => ({ from, to, shade, faces: faces(texture) });

const glyphs = {
  F: ["111", "100", "110", "100", "100"],
  A: ["010", "101", "111", "101", "101"],
  T: ["111", "010", "010", "010", "010"],
  M: ["10001", "11011", "10101", "10001", "10001"],
  N: ["1001", "1101", "1011", "1001", "1001"],
};

function letterElements(text, side) {
  const scale = 0.62;
  const gap = 0.62;
  const total = [...text].reduce((sum, char) => sum + glyphs[char][0].length * scale, 0) + (text.length - 1) * gap;
  let z = 1 + (14 - total) / 2;
  const output = [];
  for (const char of text) {
    const glyph = glyphs[char];
    for (let row = 0; row < glyph.length; row++) {
      for (let col = 0; col < glyph[row].length; col++) {
        if (glyph[row][col] !== "1") continue;
        const y1 = 10.1 - row * scale;
        const z1 = side === "west" ? z + col * scale : 16 - z - (col + 1) * scale;
        const fromX = side === "west" ? 1.56 : 14.19;
        output.push(element([fromX, y1, z1], [fromX + 0.25, y1 + scale, z1 + scale], "#label", false));
      }
    }
    z += glyph[0].length * scale + gap;
  }
  return output;
}

function lettering(westText, eastText) {
  return [
    element([1.8, 7.2, 1], [2, 11.2, 15], "#body"),
    element([14, 7.2, 1], [14.2, 11.2, 15], "#body"),
    ...letterElements(westText, "west"),
    ...letterElements(eastText, "east"),
  ];
}

const digitGlyphs = {
  0: ["111", "101", "101", "101", "111"],
  1: ["010", "110", "010", "010", "111"],
  2: ["111", "001", "111", "100", "111"],
  3: ["111", "001", "111", "001", "111"],
  4: ["101", "101", "111", "001", "001"],
  5: ["111", "100", "111", "001", "111"],
  6: ["111", "100", "111", "101", "111"],
  7: ["111", "001", "010", "010", "010"],
  8: ["111", "101", "111", "101", "111"],
  9: ["111", "101", "111", "001", "111"],
};

function countdownElements(seconds) {
  const scale = 0.42;
  const gap = 0.32;
  const text = String(seconds).padStart(2, "0");
  const output = [];
  for (const side of ["west", "east"]) {
    let z = 12.62;
    for (const digit of text) {
      const glyph = digitGlyphs[digit];
      for (let row = 0; row < glyph.length; row++) {
        for (let col = 0; col < glyph[row].length; col++) {
          if (glyph[row][col] !== "1") continue;
          const y1 = 13.23 - row * scale;
          const z1 = side === "west" ? z + col * scale : 28.15 - z - (col + 1) * scale;
          const x1 = side === "west" ? 1.10 : 14.64;
          output.push(element([x1, y1, z1], [x1 + 0.26, y1 + scale, z1 + scale], "#led", false));
        }
      }
      z += 3 * scale + gap;
    }
  }
  return output;
}

const commonBody = [
  element([3, 3, 0], [13, 13, 16], "#body"),
  element([2, 5, 0], [14, 11, 16], "#body"),
  element([5, 2, 0], [11, 14, 16], "#shadow"),
];
const back = {
  parent: "minecraft:block/block",
  ambientocclusion: false,
  textures,
  elements: [
    ...commonBody,
    element([2, 4, 1], [14, 12, 3], "#metal"),
    element([6, 6, 13], [10, 10, 16], "#metal"),
    element([0, 7, 13.5], [16, 9, 16], "#metal"),
    element([7, 0, 13.5], [9, 16, 16], "#metal"),
    element([1.35, 11.15, 12.35], [3.1, 14.1, 15.8], "#display"),
    element([12.9, 11.15, 12.35], [14.65, 14.1, 15.8], "#display"),
    ...lettering("MAN", "FAT"),
  ],
};
const front = {
  parent: "minecraft:block/block",
  ambientocclusion: false,
  textures,
  elements: [
    ...commonBody,
    element([3.5, 3.5, 0], [12.5, 12.5, 3], "#body"),
    element([5, 5, 0], [11, 11, 1], "#metal"),
    element([2, 4, 13], [14, 12, 15], "#metal"),
    ...lettering("FAT", "MAN"),
  ],
};
const fullBody = [
  ...back.elements,
  ...front.elements.map(part => ({
    ...part,
    from: [part.from[0], part.from[1], part.from[2] - 16],
    to: [part.to[0], part.to[1], part.to[2] - 16],
  })),
];

// Rear edge stays at z=16; the nose reaches z=-48. Width and height become 32.
const enlarge = part => ({
  ...part,
  from: [part.from[0] * 2, part.from[1] * 2, part.from[2] * 2 - 16],
  to: [part.to[0] * 2, part.to[1] * 2, part.to[2] * 2 - 16],
});
const fullSize = fullBody.map(enlarge);

// Clip each cuboid to one block, hiding newly cut faces at tile seams.
function tileElements(parts, segment, right, upper) {
  const xMin = right ? 16 : 0;
  const yMin = upper ? 16 : 0;
  const zMin = -16 * segment;
  const mins = [xMin, yMin, zMin];
  const lowFaces = ["west", "down", "north"];
  const highFaces = ["east", "up", "south"];
  return parts.flatMap(part => {
    const from = part.from.map((value, axis) => Math.max(value, mins[axis]));
    const to = part.to.map((value, axis) => Math.min(value, mins[axis] + 16));
    if (from.some((value, axis) => value >= to[axis])) return [];
    const clippedFaces = { ...part.faces };
    for (let axis = 0; axis < 3; axis++) {
      if (from[axis] > part.from[axis]) delete clippedFaces[lowFaces[axis]];
      if (to[axis] < part.to[axis]) delete clippedFaces[highFaces[axis]];
    }
    return [{
      ...part,
      from: from.map((value, axis) => value - mins[axis]),
      to: to.map((value, axis) => value - mins[axis]),
      faces: clippedFaces,
    }];
  });
}

const inventory = {
  parent: "minecraft:block/block",
  ambientocclusion: false,
  textures,
  display: {
    gui: { rotation: [25, 225, 0], translation: [0, 0, 0], scale: [0.58, 0.58, 0.58] },
    ground: { translation: [0, 3, 0], scale: [0.3, 0.3, 0.3] },
    fixed: { rotation: [0, 180, 0], scale: [0.5, 0.5, 0.5] },
    firstperson_righthand: { rotation: [0, 225, 0], translation: [0, 2, 0], scale: [0.4, 0.4, 0.4] },
    thirdperson_righthand: { rotation: [75, 225, 0], translation: [0, 2, 0], scale: [0.35, 0.35, 0.35] },
  },
  // Uniformly shrink the full 2x4 shape into legal inventory-model coordinates.
  elements: fullSize.map(part => ({
    ...part,
    from: [8 + (part.from[0] - 16) * 0.4, 8 + (part.from[1] - 16) * 0.4, 8 + (part.from[2] + 16) * 0.4],
    to: [8 + (part.to[0] - 16) * 0.4, 8 + (part.to[1] - 16) * 0.4, 8 + (part.to[2] + 16) * 0.4],
  })),
};

mkdirSync(root, { recursive: true });
const writeModel = (name, elements, display) => writeFileSync(resolve(root, `${name}.json`), `${JSON.stringify({
  parent: "minecraft:block/block",
  ambientocclusion: false,
  textures,
  ...(display ? { display } : {}),
  elements,
}, null, 2)}\n`);
writeModel("nuke_inventory", inventory.elements, inventory.display);

for (let segment = 0; segment < 4; segment++) {
  for (const right of [false, true]) {
    for (const upper of [false, true]) {
      writeModel(`nuke_segment_${segment}_${right ? "right" : "left"}_${upper ? "upper" : "lower"}`,
        tileElements(fullSize, segment, right, upper));
    }
  }
}
for (let seconds = 1; seconds <= 10; seconds++) {
  // Only the two exterior upper rear tiles carry the lit countdown.
  const digits = countdownElements(seconds).map(enlarge);
  for (const right of [false, true]) {
    writeModel(`nuke_countdown_${seconds}_${right ? "right" : "left"}_upper`,
      tileElements(digits, 0, right, true));
  }
}

const directions = { north: 0, east: 90, south: 180, west: 270 };
const multipart = [];
for (const [facing, rotation] of Object.entries(directions)) {
  for (let segment = 0; segment < 4; segment++) {
    for (const right of [false, true]) {
      const side = right ? "right" : "left";
      const apply = model => ({ model: `ultrasplosive:block/${model}`, ...(rotation ? { y: rotation } : {}) });
      for (const upper of [false, true]) {
        multipart.push({
          when: { facing, segment: String(segment), right: String(right), upper: String(upper) },
          apply: apply(`nuke_segment_${segment}_${side}_${upper ? "upper" : "lower"}`),
        });
      }
      if (segment !== 0) continue;
      for (let seconds = 1; seconds <= 10; seconds++) {
        multipart.push({
          when: { facing, segment: "0", right: String(right), upper: "true", fuse: String(seconds) },
          apply: apply(`nuke_countdown_${seconds}_${side}_upper`),
        });
      }
    }
  }
}
writeFileSync(resolve("src/main/resources/assets/ultrasplosive/blockstates/nuke.json"), `${JSON.stringify({ multipart }, null, 2)}\n`);

// Delete only the old 2x4x1 tile outputs after their replacements exist.
const oldSegments = Array.from({ length: 4 }, (_, segment) =>
  ["left", "right"].map(side => `nuke_segment_${segment}_${side}`)).flat();
const oldCountdowns = Array.from({ length: 10 }, (_, index) =>
  ["left", "right"].map(side => `nuke_countdown_${index + 1}_${side}`)).flat();
for (const name of [...oldSegments, ...oldCountdowns]) {
  const obsolete = resolve(root, `${name}.json`);
  if (existsSync(obsolete)) unlinkSync(obsolete);
}

const textureNames = ["body", "shadow", "metal", "label", "display", "led"];
const textureIndex = Object.fromEntries(textureNames.map((name, index) => [`#${name}`, index]));
const bbElements = [...fullSize, ...countdownElements(10).map(enlarge)].map((part, index) => ({
  name: `part_${index + 1}`,
  box_uv: false,
  rescale: false,
  locked: false,
  light_emission: 0,
  render_order: "default",
  allow_mirror_modeling: true,
  from: part.from,
  to: part.to,
  autouv: 0,
  color: 0,
  origin: [16, 16, -16],
  faces: Object.fromEntries(Object.entries(part.faces).map(([side, face]) => [side, {
    uv: [0, 0, 16, 16],
    rotation: 0,
    texture: textureIndex[face.texture],
  }])),
  type: "cube",
  uuid: `00000000-0000-4000-8000-${String(index + 1).padStart(12, "0")}`,
}));
const bbmodel = {
  meta: { format_version: "4.10", model_format: "free", box_uv: false },
  name: "Fat Man",
  model_identifier: "ultrasplosive:fat_man",
  visible_box: [2, 2, 4],
  variable_placeholders: "",
  variable_placeholder_buttons: [],
  timeline_setups: [],
  unhandled_root_fields: {},
  resolution: { width: 16, height: 16 },
  elements: bbElements,
  outliner: bbElements.map(part => part.uuid),
  textures: textureNames.map((name, index) => ({
    path: `../src/main/resources/assets/ultrasplosive/textures/block/nuke_${name}.png`,
    source: `data:image/png;base64,${readFileSync(resolve(`src/main/resources/assets/ultrasplosive/textures/block/nuke_${name}.png`)).toString("base64")}`,
    name: `nuke_${name}.png`,
    folder: "",
    namespace: "ultrasplosive",
    id: String(index),
    particle: false,
    render_mode: "default",
    render_sides: "auto",
    frame_time: 1,
    frame_order_type: "loop",
    frame_order: "",
  })),
};
writeFileSync(resolve("tools/fat_man.bbmodel"), `${JSON.stringify(bbmodel, null, 2)}\n`);
