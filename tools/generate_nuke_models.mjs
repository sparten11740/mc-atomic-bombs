import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, resolve } from "node:path";

const root = resolve("src/main/resources/assets/ultrasplosive/models/block");
const textures = {
  body: "ultrasplosive:block/nuke_body",
  shadow: "ultrasplosive:block/nuke_shadow",
  metal: "ultrasplosive:block/nuke_metal",
  label: "ultrasplosive:block/nuke_label",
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
  elements: [
    ...back.elements,
    ...front.elements.map(part => ({ ...part, from: [part.from[0], part.from[1], part.from[2] - 16], to: [part.to[0], part.to[1], part.to[2] - 16] })),
  ],
};

mkdirSync(root, { recursive: true });
for (const [name, model] of Object.entries({ nuke_back: back, nuke_front: front, nuke_inventory: inventory })) {
  const path = resolve(root, `${name}.json`);
  mkdirSync(dirname(path), { recursive: true });
  writeFileSync(path, `${JSON.stringify(model, null, 2)}\n`);
}

const textureNames = ["body", "shadow", "metal", "label"];
const textureIndex = Object.fromEntries(textureNames.map((name, index) => [`#${name}`, index]));
const bbElements = inventory.elements.map((part, index) => ({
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
  origin: [8, 8, 8],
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
  visible_box: [2, 1, 2],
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
