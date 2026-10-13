import { fileURLToPath } from "node:url";
import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { deflateSync } from "node:zlib";

// Paths are relative to the mod's folder (the one holding src/ and tools/), wherever this is run from.
const MOD_ROOT = fileURLToPath(new URL("..", import.meta.url));

// Run from anywhere: node ultrasplosive/tools/generate_nuke_textures.mjs
// Writes the 16x16 textures used by tools/fat_man.bbmodel. Colours follow the real Fat Man casing: mustard
// yellow paint with black sealant along the casing seams, dark steel fittings and a black trefoil decal.
const blockOutput = resolve(MOD_ROOT, "src/main/resources/assets/ultrasplosive/textures/block");
const guiOutput = resolve(MOD_ROOT, "src/main/resources/assets/ultrasplosive/textures/gui");
mkdirSync(blockOutput, { recursive: true });
mkdirSync(guiOutput, { recursive: true });

const SIZE = 16;
const YELLOW = [0xc8, 0xa2, 0x35];
const YELLOW_DARK = [0xb3, 0x8f, 0x2c];
const BLACK = [0x18, 0x17, 0x14];
// The creative variant borrows the look Create (and Create Propulsion's creative thruster) use for creative-only
// blocks: 8 px tiles of concentric square frames, dark purple outside, a magenta ring, dark purple heart.
// Colours sampled from createpropulsion's creative_thruster.png.
const INK = [0x1c, 0x19, 0x2c];
const PURPLE = [0x44, 0x28, 0x4f];
const PURPLE_MID = [0x54, 0x2e, 0x5d];
const PURPLE_LIGHT = [0x5d, 0x35, 0x69];
const PURPLE_DEEP = [0x32, 0x1b, 0x3c];
const MAGENTA = [0x9f, 0x5d, 0x9f];
const MAGENTA_DIM = [0x96, 0x52, 0x97];
const TOXIC = [0x7c, 0xff, 0x3a];
const TRANSPARENT = [0, 0, 0, 0];
const STEEL = [0x4a, 0x4f, 0x53];
const STEEL_DARK = [0x34, 0x38, 0x3b];
const PANEL = [0x14, 0x18, 0x1b];
const PANEL_EDGE = [0x0a, 0x0c, 0x0e];
const LED = [0xff, 0x3a, 0x2e];
const LED_DIM = [0x3a, 0x15, 0x14];

// Deterministic noise so regenerating the textures is reproducible. Each texture reseeds from its own name,
// so adding or removing a texture never changes the pixels of the others.
let seed = 0x4661744d;
function reseed(name) {
  seed = 0x4661744d;
  for (const char of name) seed = Math.imul(seed ^ char.charCodeAt(0), 0x01000193) | 0;
}
function random() {
  seed = (seed + 0x6d2b79f5) | 0;
  let value = Math.imul(seed ^ (seed >>> 15), 1 | seed);
  value = (value + Math.imul(value ^ (value >>> 7), 61 | value)) ^ value;
  return ((value ^ (value >>> 14)) >>> 0) / 4294967296;
}

const crcTable = Array.from({ length: 256 }, (_, n) => {
  let c = n;
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  return c >>> 0;
});
function crc32(buffer) {
  let crc = 0xffffffff;
  for (const byte of buffer) crc = crcTable[(crc ^ byte) & 0xff] ^ (crc >>> 8);
  return (crc ^ 0xffffffff) >>> 0;
}
function chunk(type, data) {
  const length = Buffer.alloc(4);
  length.writeUInt32BE(data.length);
  const typeAndData = Buffer.concat([Buffer.from(type, "ascii"), data]);
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(typeAndData));
  return Buffer.concat([length, typeAndData, crc]);
}
function encodePng(pixels) {
  const height = pixels.length;
  const width = pixels[0].length;
  const header = Buffer.alloc(13);
  header.writeUInt32BE(width, 0);
  header.writeUInt32BE(height, 4);
  header[8] = 8; // bit depth
  header[9] = 6; // RGBA
  const raw = Buffer.alloc((width * 4 + 1) * height);
  for (let y = 0; y < height; y++) {
    raw[y * (width * 4 + 1)] = 0; // filter: none
    for (let x = 0; x < width; x++) {
      const [r, g, b, a = 255] = pixels[y][x];
      raw.set([r, g, b, a], y * (width * 4 + 1) + 1 + x * 4);
    }
  }
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk("IHDR", header),
    chunk("IDAT", deflateSync(raw, { level: 9 })),
    chunk("IEND", Buffer.alloc(0)),
  ]);
}

const clamp = value => Math.max(0, Math.min(255, Math.round(value)));
const shade = (color, amount) => color.map(channel => clamp(channel + amount));
const mix = (a, b, t) => a.map((channel, i) => clamp(channel + (b[i] - channel) * t));

/** Flat colour with gentle per-pixel noise so large surfaces do not look like plastic. */
function noisy(color, spread, blotchColor = null, blotchChance = 0) {
  return Array.from({ length: SIZE }, () => Array.from({ length: SIZE }, () => {
    const base = blotchColor && random() < blotchChance ? blotchColor : color;
    return shade(base, (random() - 0.5) * 2 * spread);
  }));
}

function withStripe(pixels, x0, x1, color) {
  return pixels.map(row => row.map((pixel, x) => (x >= x0 && x < x1 ? shade(color, (random() - 0.5) * 6) : pixel)));
}

function withRow(pixels, y0, y1, color) {
  return pixels.map((row, y) => (y >= y0 && y < y1 ? row.map(() => shade(color, (random() - 0.5) * 6)) : row));
}

/**
 * Radiation trefoil, supersampled so the curves read cleanly. `background` is a pixel grid to draw over, or null
 * for a transparent image (then `color` is laid down with coverage as alpha, for GUI use).
 */
function trefoil(size = SIZE, background = noisy(YELLOW, 4), color = BLACK) {
  const samples = 4;
  const scale = size / 16;
  const pixels = [];
  for (let y = 0; y < size; y++) {
    const row = [];
    for (let x = 0; x < size; x++) {
      let coverage = 0;
      for (let sy = 0; sy < samples; sy++) {
        for (let sx = 0; sx < samples; sx++) {
          const px = (x + (sx + 0.5) / samples) / scale - 8;
          const py = (y + (sy + 0.5) / samples) / scale - 8;
          const r = Math.hypot(px, py);
          // Angle measured so that one blade points straight up.
          const angle = ((Math.atan2(-py, px) * 180) / Math.PI + 360) % 360;
          const inBlade = r >= 2.3 && r <= 7.4 && [90, 210, 330].some(center => {
            const delta = Math.abs(((angle - center + 540) % 360) - 180);
            return delta <= 30;
          });
          const inHub = r <= 1.35;
          const inRing = r > 7.4 && r <= 7.9;
          if (inBlade || inHub || inRing) coverage++;
        }
      }
      const amount = coverage / (samples * samples);
      row.push(background ? mix(background[y][x], color, amount) : [...color, Math.round(255 * amount)]);
    }
    pixels.push(row);
  }
  return pixels;
}

/** Create-style creative pattern: 8 px tiles of concentric frames, each ring one step from the tile edge. */
function creativeTiles() {
  return Array.from({ length: SIZE }, (_, y) => Array.from({ length: SIZE }, (_, x) => {
    const tx = x % 8;
    const ty = y % 8;
    const ring = Math.min(tx, 7 - tx, ty, 7 - ty);
    let base;
    switch (ring) {
      case 0: base = INK; break;
      case 1: base = random() < 0.3 ? PURPLE_MID : PURPLE; break;
      case 2: base = random() < 0.3 ? MAGENTA_DIM : MAGENTA; break;
      default: base = PURPLE_DEEP;
    }
    return shade(base, (random() - 0.5) * 6);
  }));
}

/** The creative bomb's control panel face: a dark screen with faint green readouts and a status lamp. */
function screenPanel() {
  const pixels = Array.from({ length: SIZE }, () => Array.from({ length: SIZE }, () => shade(PANEL, (random() - 0.5) * 4)));
  for (let i = 0; i < SIZE; i++) {
    pixels[0][i] = PURPLE_LIGHT;
    pixels[SIZE - 1][i] = PURPLE_LIGHT;
    pixels[i][0] = PURPLE_LIGHT;
    pixels[i][SIZE - 1] = PURPLE_LIGHT;
  }
  const dim = mix(PANEL, TOXIC, 0.45);
  for (const [row, from, to] of [[3, 2, 11], [5, 2, 8], [7, 2, 12], [9, 2, 6]]) {
    for (let x = from; x <= to; x++) pixels[row][x] = x === to ? TOXIC : dim;
  }
  for (let y = 11; y <= 13; y++) for (let x = 10; x <= 13; x++) pixels[y][x] = mix(PANEL, MAGENTA, 0.7);
  pixels[12][11] = MAGENTA;
  return pixels;
}

/** Diagonal yellow/black stripes at an arbitrary size, for the GUI frame. */
function hazardStrip(width, height) {
  return Array.from({ length: height }, (_, y) => Array.from({ length: width }, (_, x) =>
    shade(Math.floor(((x + y) % 8) / 4) === 0 ? YELLOW : BLACK, (random() - 0.5) * 6)));
}

const glyphs = {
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

/** Draws text centred horizontally with its top row at `top`, each glyph pixel scaled by `scale`. */
function drawText(pixels, text, top, color, scale = 1, gap = 1) {
  const width = [...text].reduce((sum, char) => sum + glyphs[char][0].length * scale, 0) + (text.length - 1) * gap;
  let x = Math.floor((SIZE - width) / 2);
  for (const char of text) {
    const glyph = glyphs[char];
    glyph.forEach((rowBits, row) => {
      [...rowBits].forEach((bit, col) => {
        if (bit !== "1") return;
        for (let dy = 0; dy < scale; dy++) {
          for (let dx = 0; dx < scale; dx++) {
            const px = x + col * scale + dx;
            const py = top + row * scale + dy;
            if (px >= 0 && px < SIZE && py >= 0 && py < SIZE) pixels[py][px] = color;
          }
        }
      });
    });
    x += glyph[0].length * scale + gap;
  }
  return pixels;
}

function panel() {
  const pixels = noisy(PANEL, 3);
  for (let i = 0; i < SIZE; i++) {
    pixels[0][i] = PANEL_EDGE;
    pixels[SIZE - 1][i] = PANEL_EDGE;
    pixels[i][0] = PANEL_EDGE;
    pixels[i][SIZE - 1] = PANEL_EDGE;
  }
  return pixels;
}

function countdown(seconds) {
  const pixels = panel();
  // Faint unlit "88" behind the lit digits, like a real seven-segment display.
  drawText(pixels, "88", 3, LED_DIM, 2);
  return drawText(pixels, String(seconds).padStart(2, "0"), 3, LED, 2);
}

/** Diagonal hazard stripes for the cradle. */
function hazard(light = YELLOW, dark = BLACK) {
  return Array.from({ length: SIZE }, (_, y) => Array.from({ length: SIZE }, (_, x) =>
    shade(Math.floor(((x + y) % 8) / 4) === 0 ? light : dark, (random() - 0.5) * 6)));
}

/** Warning beacon lens: a domed red disc, brighter when lit. */
function lamp(lit) {
  const base = lit ? [0xff, 0x2a, 0x1e] : [0x7a, 0x12, 0x10];
  const rim = lit ? [0xff, 0x8a, 0x70] : [0x4a, 0x0c, 0x0a];
  return Array.from({ length: SIZE }, (_, y) => Array.from({ length: SIZE }, (_, x) => {
    const r = Math.hypot(x - 7.5, y - 7.5);
    if (r > 7.6) return STEEL_DARK;
    if (lit && r < 2.5) return [0xff, 0xd8, 0xc8];
    return shade(r > 6.2 ? rim : base, (random() - 0.5) * 8);
  }));
}

/** Matte red knob for the arming lever, with a soft highlight. */
function knob() {
  return Array.from({ length: SIZE }, (_, y) => Array.from({ length: SIZE }, (_, x) => {
    const highlight = x >= 4 && x <= 7 && y >= 3 && y <= 6 ? 50 : 0;
    return shade([0xc8, 0x22, 0x1c], highlight + (random() - 0.5) * 10);
  }));
}

/** Hardened steel with diagonal grooves, for the burrower's drill; on its tapering stages the grooves read as a spiral. */
function drill() {
  return Array.from({ length: SIZE }, (_, y) => Array.from({ length: SIZE }, (_, x) => {
    const groove = (x + y) % 5 === 0;
    const edge = (x + y) % 5 === 1;
    return shade(groove ? STEEL_DARK : edge ? [0x9a, 0xa2, 0xa8] : [0x6e, 0x76, 0x7c], (random() - 0.5) * 8);
  }));
}

const textures = {
  seeker_drill: () => drill(),
  nuke_knob: () => knob(),
  nuke_hazard: () => hazard(),
  nuke_lamp: () => lamp(false),
  nuke_lamp_on: () => lamp(true),
  nuke_body: () => noisy(YELLOW, 7, YELLOW_DARK, 0.08),
  // Casing yellow with a black sealant seam down the middle, in both orientations: the top and bottom facets
  // of the body ring map the seam along u, the side facets along v, giving the casing four meridian seams.
  nuke_body_seam: () => withStripe(noisy(YELLOW, 7, YELLOW_DARK, 0.08), 7, 8, BLACK),
  nuke_body_seam_h: () => withRow(noisy(YELLOW, 7, YELLOW_DARK, 0.08), 7, 8, BLACK),
  nuke_seam: () => noisy(BLACK, 5),
  nuke_metal: () => noisy(STEEL, 6, STEEL_DARK, 0.2),
  nuke_metal_dark: () => noisy(STEEL_DARK, 5),
  nuke_trefoil: () => trefoil(),
  nuke_display: () => drawText(panel(), "88", 3, LED_DIM, 2),
  nuke_panel: () => screenPanel(),
  // Creative variant skins; the exporter swaps these in for the body, seams, hazard stripes and trefoil.
  creative_nuke_body: () => creativeTiles(),
  creative_nuke_body_seam: () => withStripe(creativeTiles(), 7, 8, INK),
  creative_nuke_body_seam_h: () => withRow(creativeTiles(), 7, 8, INK),
  creative_nuke_hazard: () => hazard(MAGENTA, PURPLE_DEEP),
  // Toxic green on the dark purple, matching the control panel's trefoil, so it reads from a distance.
  creative_nuke_trefoil: () => trefoil(SIZE, noisy(PURPLE_DEEP, 4), TOXIC),
  // Control panel screen dressing.
  "gui/trefoil": () => trefoil(64, null, TOXIC),
  "gui/hazard": () => hazardStrip(16, 8),
  // Status effect icon (18x18, transparent background).
  "mob_effect/radiation": () => trefoil(18, null, TOXIC),
};
for (let seconds = 1; seconds <= 10; seconds++) {
  textures[`nuke_display_${seconds}`] = () => countdown(seconds);
}

const texturesRoot = resolve(MOD_ROOT, "src/main/resources/assets/ultrasplosive/textures");
for (const [name, generate] of Object.entries(textures)) {
  reseed(name);
  // Names with a folder ("gui/trefoil") land in that textures subfolder; bare names are block textures.
  const target = name.includes("/") ? resolve(texturesRoot, `${name}.png`) : resolve(blockOutput, `${name}.png`);
  mkdirSync(resolve(target, ".."), { recursive: true });
  writeFileSync(target, encodePng(generate()));
}
console.log(`Wrote ${Object.keys(textures).length} textures to ${blockOutput} and ${guiOutput}`);
