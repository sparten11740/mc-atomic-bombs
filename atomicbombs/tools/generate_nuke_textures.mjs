import { fileURLToPath } from "node:url";
import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { deflateSync } from "node:zlib";

// Paths are relative to the mod's folder (the one holding src/ and tools/), wherever this is run from.
const MOD_ROOT = fileURLToPath(new URL("..", import.meta.url));

// Run from anywhere: node atomicbombs/tools/generate_nuke_textures.mjs
// Writes the 16x16 textures used by tools/fat_man.bbmodel. Colours follow the real Fat Man casing: mustard
// yellow paint with black sealant along the casing seams, dark steel fittings and a black trefoil decal.
const blockOutput = resolve(MOD_ROOT, "src/main/resources/assets/atomicbombs/textures/block");
const guiOutput = resolve(MOD_ROOT, "src/main/resources/assets/atomicbombs/textures/gui");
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
const NAVAL_GREY = [0x80, 0x88, 0x8e];
const NAVAL_GREY_DARK = [0x6e, 0x76, 0x7c];
const NOSE_RED = [0xaa, 0x30, 0x28];
const NOSE_RED_DARK = [0x92, 0x26, 0x20];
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

/**
 * One lit digit on its own, for Sundial's countdown: drawn where the first digit of nuke_display's "88" is (u 1..7,
 * v 3..13), the rest clear. The exporter lays it over either digit of the screens, so the screen shows through.
 */
function litDigit(digit) {
  const pixels = Array.from({ length: SIZE }, () => Array(SIZE).fill(TRANSPARENT));
  glyphs[digit].forEach((rowBits, row) => [...rowBits].forEach((bit, col) => {
    if (bit !== "1") return;
    for (let dy = 0; dy < 2; dy++) {
      for (let dx = 0; dx < 2; dx++) pixels[3 + row * 2 + dy][1 + col * 2 + dx] = LED;
    }
  }));
  return pixels;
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

const CORE_HOT = [0xf2, 0xff, 0xdc];
const CORE_GREEN = [0x3c, 0xc4, 0x22];
const CORE_DEEP = [0x16, 0x52, 0x12];

/**
 * The Plutonium Core, the part both survival bombs are crafted round: a sphere glowing toxic green, white-hot where
 * the light catches it (upper left, like the game's own items), darkening to a deep green rim, with a steel seam
 * round its middle where its two halves meet, so it reads as a machined part rather than a slimeball. A faint halo
 * of its own light makes it glow in the inventory. The disc is supersampled so its rim stays round.
 */
function plutoniumCore() {
  const samples = 4;
  const radius = 5.6;
  const haloReach = 2.2;
  const center = SIZE / 2;
  return Array.from({ length: SIZE }, (_, y) => Array.from({ length: SIZE }, (_, x) => {
    let coverage = 0;
    for (let sy = 0; sy < samples; sy++) {
      for (let sx = 0; sx < samples; sx++) {
        if (Math.hypot(x + (sx + 0.5) / samples - center, y + (sy + 0.5) / samples - center) <= radius) coverage++;
      }
    }
    const distance = Math.hypot(x + 0.5 - center, y + 0.5 - center);
    const halo = Math.max(0, 1 - (distance - radius) / haloReach);
    const haloAlpha = Math.round(110 * halo * halo);
    if (coverage === 0) return haloAlpha > 0 ? [...TOXIC, haloAlpha] : TRANSPARENT;
    // Lit from a point up and to the left of the centre; the ramp runs hot, toxic, green, then deep at the rim.
    const light = Math.hypot(x + 0.5 - (center - 1.8), y + 0.5 - (center - 1.8)) / (radius + 1.8);
    const ramp = light < 0.3 ? mix(CORE_HOT, TOXIC, light / 0.3)
      : light < 0.7 ? mix(TOXIC, CORE_GREEN, (light - 0.3) / 0.4)
      : mix(CORE_GREEN, CORE_DEEP, Math.min(1, (light - 0.7) / 0.3));
    const rim = distance > radius - 1 ? mix(ramp, CORE_DEEP, 0.55) : ramp;
    const seam = y === center ? mix(STEEL_DARK, rim, 0.25) : rim;
    const body = shade(seam, (random() - 0.5) * 10);
    // Pixels the rim only partly covers blend into the halo.
    const amount = coverage / (samples * samples);
    return amount === 1 ? body : [...mix(TOXIC, body, amount), Math.round(haloAlpha + (255 - haloAlpha) * amount)];
  }));
}

// --- Sundial ------------------------------------------------------------------------------------------------
// A test device, not a weapon anyone painted for show: weathered, riveted steel plate, safety-yellow paint worn
// through to the steel, hazard stripes, stencilled trefoil placards, and steel rings with amber warning lamps.
/** Smooth value noise in 0..1 over a grid of the given cell size, from the current seed. */
function valueNoise(width, height, cell) {
  const columns = Math.ceil(width / cell) + 2;
  const rows = Math.ceil(height / cell) + 2;
  const grid = Array.from({ length: rows }, () => Array.from({ length: columns }, () => random()));
  const smooth = t => t * t * (3 - 2 * t);
  return (x, y) => {
    const gx = x / cell;
    const gy = y / cell;
    const x0 = Math.floor(gx);
    const y0 = Math.floor(gy);
    const tx = smooth(gx - x0);
    const ty = smooth(gy - y0);
    const top = grid[y0][x0] + (grid[y0][x0 + 1] - grid[y0][x0]) * tx;
    const bottom = grid[y0 + 1][x0] + (grid[y0 + 1][x0 + 1] - grid[y0 + 1][x0]) * tx;
    return top + (bottom - top) * ty;
  };
}

/** A glow as grey levels: brightness in the colour, the same in alpha; black is clear. */
const glow = value => {
  const level = clamp(255 * Math.max(0, Math.min(1, value)));
  return [level, level, level, level];
};

/** The fireball: a white-hot core fading out through a soft, boiling rim. */
function skyFireball(size) {
  const noise = valueNoise(size, size, 6);
  return Array.from({ length: size }, (_, y) => Array.from({ length: size }, (_, x) => {
    const distance = Math.hypot(x + 0.5 - size / 2, y + 0.5 - size / 2) / (size / 2);
    const rim = 0.82 + 0.18 * noise(x, y);
    return glow(distance >= rim ? 0 : Math.pow(1 - distance / rim, 0.7) * (0.85 + 0.15 * noise(y, x)));
  }));
}

/**
 * The mushroom cloud, standing on the bottom edge: a stem rising into a broad, flattened cap, with a skirt ring
 * part way up. Brightest where the fire still glows inside (the cap's underside and the stem's core), billowing at
 * every edge.
 */
function skyPlume(width, height) {
  const noise = valueNoise(width, height, 5);
  const fine = valueNoise(width, height, 2);
  const capY = height * 0.24;
  const capHalfWidth = width * 0.46;
  const capHalfHeight = height * 0.18;
  const skirtY = height * 0.52;
  return Array.from({ length: height }, (_, y) => Array.from({ length: width }, (_, x) => {
    const dx = x + 0.5 - width / 2;
    const billow = 0.78 + 0.3 * noise(x, y) + 0.08 * fine(x, y);
    // Cap: an ellipse, a little flatter on top than below.
    const capDy = (y + 0.5 - capY) / (y < capY ? capHalfHeight * 0.85 : capHalfHeight);
    const cap = 1 - Math.hypot(dx / capHalfWidth, capDy);
    // Stem: narrow at the cap, flaring toward the ground.
    const along = Math.max(0, (y - capY) / (height - capY));
    const stemHalfWidth = width * (0.08 + 0.1 * along * along);
    const stem = y > capY ? 1 - Math.abs(dx) / stemHalfWidth : 0;
    // Skirt: a thin ring of condensation round the stem.
    const skirt = 1 - Math.hypot(dx / (width * 0.24), (y + 0.5 - skirtY) / (height * 0.022));
    let density = Math.max(cap * 1.8, stem * 1.1, skirt * 0.6) * billow;
    density = Math.max(0, Math.min(1, density));
    // The fire inside: the cap's underside and the stem's core glow brightest.
    const heat = Math.max(0, 1 - Math.abs(capDy - 0.35) * 1.5) * 0.5 + Math.max(0, stem) * 0.2;
    return glow(density * (0.55 + heat));
  }));
}

const PLATE = [0x4a, 0x4e, 0x51];
const PLATE_DARK = [0x33, 0x36, 0x39];
const GRIME = [0x2b, 0x2a, 0x27];
const RIVET = [0x6a, 0x6e, 0x70];
const BAND = [0x2c, 0x2f, 0x32];
const WORN_YELLOW = [0xb2, 0x8f, 0x2e];

/** Steel plate with grime streaking down it and a column of rivets near each edge. */
function plate() {
  const pixels = noisy(PLATE, 5, PLATE_DARK, 0.06);
  for (let x = 0; x < SIZE; x++) {
    if (random() < 0.25) {
      const start = Math.floor(random() * SIZE);
      for (let y = start; y < Math.min(SIZE, start + 3 + Math.floor(random() * 6)); y++) pixels[y][x] = mix(pixels[y][x], GRIME, 0.35);
    }
  }
  for (let y = 2; y < SIZE; y += 4) {
    pixels[y][1] = shade(RIVET, (random() - 0.5) * 10);
    pixels[y][14] = shade(RIVET, (random() - 0.5) * 10);
  }
  return pixels;
}

/** The plate with a welded seam across its top and a row of rivets under it. */
function plateSeam() {
  const pixels = plate();
  for (let x = 0; x < SIZE; x++) {
    pixels[0][x] = shade(PLATE_DARK, -12);
    if (x % 3 === 1) pixels[2][x] = shade(RIVET, (random() - 0.5) * 10);
  }
  return pixels;
}

/** Safety-yellow paint on steel, chipped and worn through in places. */
function yellowPaint() {
  return noisy(WORN_YELLOW, 7, shade(WORN_YELLOW, -22), 0.1)
    .map(row => row.map(pixel => (random() < 0.06 ? shade(PLATE, (random() - 0.5) * 10) : pixel)));
}

/** Hazard stripes, the paint worn through to bare steel in places. */
function wornHazard() {
  return hazard(WORN_YELLOW, BAND).map(row => row.map(pixel => (random() < 0.08 ? shade(PLATE, (random() - 0.5) * 10) : pixel)));
}

/** A bolted steel placard with a symbol stencilled on in faded paint, a few pixels of it flaked off. */
function placard(symbol, paint, background) {
  return symbol.map((row, y) => row.map((pixel, x) => {
    const edge = x === 0 || y === 0 || x === SIZE - 1 || y === SIZE - 1;
    const bolt = (x === 1 || x === SIZE - 2) && (y === 1 || y === SIZE - 2);
    if (bolt) return RIVET;
    if (edge) return shade(PLATE_DARK, -10);
    return pixel ? (random() < 0.12 ? background : shade(paint, (random() - 0.5) * 12)) : shade(background, (random() - 0.5) * 8);
  }));
}

/** The trefoil as a stencil mask, from the same geometry as the casing decal, without its outer ring. */
const TREFOIL_STENCIL = trefoil(SIZE, Array.from({ length: SIZE }, () => Array(SIZE).fill([0, 0, 0])), [255, 255, 255])
  .map((row, y) => row.map((pixel, x) => pixel[0] > 128 && Math.hypot(x - 7.5, y - 7.5) < 7.2));

/** The rings that turn round the casing when armed: dark steel bands with a groove along each edge. */
function ring() {
  return Array.from({ length: SIZE }, (_, y) => Array.from({ length: SIZE }, () => {
    if (y === 0 || y === SIZE - 1) return shade(PLATE_DARK, -14);
    const groove = y === 3 || y === SIZE - 4;
    return shade(groove ? shade(BAND, -10) : BAND, (random() - 0.5) * 8);
  }));
}

/** A steel pipe run with a collar every half block. */
function pipe() {
  return Array.from({ length: SIZE }, (_, y) => Array.from({ length: SIZE }, (_, x) =>
    shade(y % 8 === 0 ? RIVET : x < 4 ? shade(PLATE, 14) : PLATE, (random() - 0.5) * 8)));
}

/** Black rubber cable jacket with a faint ribbing. */
function cable() {
  return Array.from({ length: SIZE }, (_, y) => Array.from({ length: SIZE }, () =>
    shade(y % 4 === 0 ? [0x24, 0x24, 0x24] : [0x18, 0x18, 0x18], (random() - 0.5) * 6)));
}

const textures = {
  sundial_plate: () => plate(),
  sundial_plate_seam: () => plateSeam(),
  sundial_band: () => noisy(BAND, 5),
  sundial_hazard: () => wornHazard(),
  sundial_yellow: () => yellowPaint(),
  sundial_placard_trefoil: () => placard(TREFOIL_STENCIL, WORN_YELLOW, [0x1e, 0x1e, 0x1d]),
  sundial_ring: () => ring(),
  sundial_pipe: () => pipe(),
  sundial_cable: () => cable(),
  seeker_drill: () => drill(),
  // The seeker's naval grey casing and red nose cone, so it never passes for a small Fat Man.
  seeker_body: () => noisy(NAVAL_GREY, 6, NAVAL_GREY_DARK, 0.08),
  seeker_nose: () => noisy(NOSE_RED, 6, NOSE_RED_DARK, 0.08),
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
  // Item sprite for the bombs' crafting part (16x16, transparent background).
  "item/plutonium_core": () => plutoniumCore(),
};
// Sundial's plume as seen from far away, drawn into the sky on 26.x (SkyRendererMixin). Both are glows: the sky
// pipeline adds them onto the sky, so black is clear and the code tints them by age (white-hot, then orange, then
// a dull red). The plume sprite is square: its quad is as wide as it is tall.
textures["environment/celestial/sundial_fireball"] = () => skyFireball(64);
textures["environment/celestial/sundial_plume"] = () => skyPlume(128, 128);

const smoothstep = (low, high, value) => {
  const t = Math.max(0, Math.min(1, (value - low) / (high - low)));
  return t * t * (3 - 2 * t);
};

/** Smooth value noise in 0..1 that tiles: it repeats every size pixels both ways. The cell must divide the size. */
function tileableNoise(size, cell) {
  const cells = size / cell;
  const grid = Array.from({ length: cells }, () => Array.from({ length: cells }, () => random()));
  const wrap = i => ((i % cells) + cells) % cells;
  const smooth = t => t * t * (3 - 2 * t);
  return (x, y) => {
    const gx = x / cell;
    const gy = y / cell;
    const x0 = Math.floor(gx);
    const y0 = Math.floor(gy);
    const tx = smooth(gx - x0);
    const ty = smooth(gy - y0);
    const row = grid[wrap(y0)];
    const next = grid[wrap(y0 + 1)];
    const top = row[wrap(x0)] + (row[wrap(x0 + 1)] - row[wrap(x0)]) * tx;
    const bottom = next[wrap(x0)] + (next[wrap(x0 + 1)] - next[wrap(x0)]) * tx;
    return top + (bottom - top) * ty;
  };
}

/** Octaves of tiling noise, coarse to fine, each half as strong as the one before: fractal detail in 0..1. */
function tileableFractal(size, cells) {
  const octaves = cells.map(cell => tileableNoise(size, cell));
  return (x, y) => {
    let sum = 0;
    let weight = 0;
    let amplitude = 1;
    for (const octave of octaves) {
      sum += octave(x, y) * amplitude;
      weight += amplitude;
      amplitude /= 2;
    }
    return sum / weight;
  };
}

/**
 * The overcast of soot that covers the sky after Sundial (SootSkyClient): billows of smoke as grey levels, white
 * where it is thickest, tiling so the sky can drift it forever. The billows are looked up through a warped grid, so
 * they fold into each other like churning smoke instead of lying in blobs. Opaque throughout: the sky adds it on as
 * light or darkens by it, never blends it by alpha. Its .mcmeta asks for smooth sampling, since it is stretched
 * across the whole sky.
 */
function sootClouds(size) {
  const billows = tileableFractal(size, [64, 32, 16, 8]);
  const warpX = tileableFractal(size, [128, 64]);
  const warpY = tileableFractal(size, [128, 64]);
  const density = Array.from({ length: size }, (_, y) => Array.from({ length: size }, (_, x) =>
    billows(x + (warpX(x, y) - 0.5) * 12, y + (warpY(x, y) - 0.5) * 12)));
  // Fractal noise bunches round the middle; stretch the bulk of it over the whole range, from clear gaps to thick
  // smoke, by where its values actually fall.
  const sorted = density.flat().sort((a, b) => a - b);
  const low = sorted[Math.floor(sorted.length * 0.04)];
  const high = sorted[Math.floor(sorted.length * 0.97)];
  return density.map(row => row.map(value => {
    const level = clamp(255 * smoothstep(low, high, value));
    return [level, level, level, 255];
  }));
}

/**
 * The sun as it shows through the soot (SootSkyClient): no disc to speak of, only a dim, soft smudge of light in a
 * wide halo, as grey levels on black that the sky adds on as light. Smoothly sampled, like the clouds.
 */
function sootSun(size) {
  return Array.from({ length: size }, (_, y) => Array.from({ length: size }, (_, x) => {
    const distance = Math.hypot(x + 0.5 - size / 2, y + 0.5 - size / 2) / (size / 2);
    const core = 1 - smoothstep(0.1, 0.32, distance);
    const halo = 0.4 * Math.pow(Math.max(0, 1 - distance), 2.2);
    const level = clamp(255 * Math.min(1, core + halo));
    return [level, level, level, 255];
  }));
}
// Plain textures rather than celestial sprites: the clouds are tiled across the sky, which an atlas sprite cannot be.
textures["environment/soot_clouds"] = () => sootClouds(256);
textures["environment/soot_sun"] = () => sootSun(64);
/**
 * The frost that creeps in from the edges of the view as a player freezes in the nuclear winter (and in powder
 * snow): an override of the game's powder snow outline, which is a heavy, nearly opaque crust. This one is fine
 * veins of ice, translucent, reaching a third of the way in from each edge and thinning to nothing.
 */
function frost(size) {
  const warpX = valueNoise(size, size, 17);
  const warpY = valueNoise(size, size, 19);
  const fine = valueNoise(size, size, 4);
  const coarse = valueNoise(size, size, 11);
  const mist = valueNoise(size, size, 28);
  const inside = value => Math.min(size - 1, Math.max(0, value));
  return Array.from({ length: size }, (_, y) => Array.from({ length: size }, (_, x) => {
    // 0 at the edge of the view, 1 at its centre; the frost only reaches the outer third, thinning fast.
    const inward = Math.min(x, y, size - 1 - x, size - 1 - y) / (size / 2);
    const reach = Math.max(0, 1 - inward / 0.3);
    if (reach <= 0) return [0, 0, 0, 0];
    // The noise's ridges, sharpened into hairlines, looked up through a warped grid so the veins wander the way
    // frost does instead of lying on a lattice: a fine web with a few broader branches through it.
    const wx = inside(x + (warpX(x, y) - 0.5) * 14);
    const wy = inside(y + (warpY(x, y) - 0.5) * 14);
    const web = Math.pow(1 - Math.abs(2 * fine(wx, wy) - 1), 10);
    const branch = Math.pow(1 - Math.abs(2 * coarse(wx, wy) - 1), 7) * 0.7;
    const vein = Math.max(web, branch);
    const haze = 0.06 * mist(x, y);
    const sparkle = random() < 0.003 * reach ? 0.2 : 0;
    const alpha = Math.min(0.32, (0.45 * vein + haze) * Math.pow(reach, 1.6) + sparkle);
    return [clamp(222 + 33 * vein), clamp(240 + 15 * vein), 255, clamp(255 * alpha)];
  }));
}
// Vanilla's texture is 256 by 256 and is drawn stretched over the whole view.
textures["minecraft:misc/powder_snow_outline"] = () => frost(256);
for (let seconds = 1; seconds <= 10; seconds++) {
  textures[`nuke_display_${seconds}`] = () => countdown(seconds);
}
for (let digit = 0; digit <= 9; digit++) {
  textures[`sundial_digit_${digit}`] = () => litDigit(digit);
}

/**
 * A torn shard of Sundial's plating for the burst as Gnomon goes off (ShrapnelParticle): a jagged plate round the
 * middle, clear around it, with a darker torn edge and a rivet or two. Light steel, since the particle tints it, from
 * white-hot through orange to the steel's own grey as it cools.
 */
function hullShard() {
  const corners = 5 + Math.floor(random() * 3);
  const points = Array.from({ length: corners }, (_, i) => {
    const angle = (i + random() * 0.7) / corners * Math.PI * 2;
    const reach = 3 + random() * 4.5;
    return [7.5 + Math.cos(angle) * reach, 7.5 + Math.sin(angle) * reach];
  });
  const inside = (x, y) => {
    let crossings = false;
    for (let i = 0, j = points.length - 1; i < points.length; j = i++) {
      const [xi, yi] = points[i];
      const [xj, yj] = points[j];
      if ((yi > y) !== (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) crossings = !crossings;
    }
    return crossings;
  };
  const steel = noisy([0xb4, 0xb9, 0xbd], 8, [0x98, 0x9d, 0xa2], 0.15);
  return steel.map((row, y) => row.map((pixel, x) => {
    if (!inside(x + 0.5, y + 0.5)) return TRANSPARENT;
    const edge = !inside(x - 0.5, y + 0.5) || !inside(x + 1.5, y + 0.5) || !inside(x + 0.5, y - 0.5) || !inside(x + 0.5, y + 1.5);
    if (edge) return shade(pixel, -45);
    return (x + y) % 7 === 0 && random() < 0.3 ? [0xe0, 0xe4, 0xe8] : pixel;
  }));
}
for (let shard = 0; shard < 4; shard++) {
  textures[`particle/hull_shard_${shard}`] = () => hullShard();
}

const texturesRoot = resolve(MOD_ROOT, "src/main/resources/assets/atomicbombs/textures");
const vanillaTexturesRoot = resolve(MOD_ROOT, "src/main/resources/assets/minecraft/textures");
for (const [name, generate] of Object.entries(textures)) {
  reseed(name);
  // Names with a folder ("gui/trefoil") land in that textures subfolder; bare names are block textures; a
  // "minecraft:" prefix overrides one of the game's own textures.
  const target = name.startsWith("minecraft:") ? resolve(vanillaTexturesRoot, `${name.slice("minecraft:".length)}.png`)
    : name.includes("/") ? resolve(texturesRoot, `${name}.png`) : resolve(blockOutput, `${name}.png`);
  mkdirSync(resolve(target, ".."), { recursive: true });
  writeFileSync(target, encodePng(generate()));
}
console.log(`Wrote ${Object.keys(textures).length} textures to ${blockOutput} and ${guiOutput}`);
