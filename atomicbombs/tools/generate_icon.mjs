import { fileURLToPath } from "node:url";
import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { deflateSync } from "node:zlib";

// Paths are relative to the mod's folder (the one holding src/ and tools/), wherever this is run from.
const MOD_ROOT = fileURLToPath(new URL("..", import.meta.url));

// Run from anywhere: node atomicbombs/tools/generate_icon.mjs
// Draws the mod's icon as 64x64 pixel art: the trefoil from the mod's own signs, black on a yellow badge, in front of
// a faded mushroom cloud rising over a burning treeline at dusk. Writes it scaled 8x for the CurseForge project
// (docs/icon.png) and 2x as the logo the mod lists show (assets/atomicbombs/icon.png).
const outputs = [
  { path: resolve(MOD_ROOT, "../docs/icon.png"), scale: 8 },
  { path: resolve(MOD_ROOT, "src/main/resources/assets/atomicbombs/icon.png"), scale: 2 },
];
const SIZE = 64;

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
function encodePng(image) {
  const header = Buffer.alloc(13);
  header.writeUInt32BE(image.w, 0);
  header.writeUInt32BE(image.h, 4);
  header[8] = 8;
  header[9] = 6;
  const stride = image.w * 4;
  const raw = Buffer.alloc((stride + 1) * image.h);
  for (let y = 0; y < image.h; y++) {
    Buffer.from(image.px.buffer, image.px.byteOffset + y * stride, stride).copy(raw, y * (stride + 1) + 1);
  }
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk("IHDR", header),
    chunk("IDAT", deflateSync(raw, { level: 9 })),
    chunk("IEND", Buffer.alloc(0)),
  ]);
}

// ---------- drawing ----------
const canvas = (w = SIZE, h = SIZE) => ({ w, h, px: new Uint8Array(w * h * 4) });
const hex = (s) => [1, 3, 5].map((i) => parseInt(s.slice(i, i + 2), 16));
const mix = (a, b, t) => a.map((v, i) => Math.round(v + (b[i] - v) * t));
const clamp = (v, lo = 0, hi = 1) => Math.max(lo, Math.min(hi, v));
function put(image, x, y, colour, alpha = 255) {
  x = Math.floor(x);
  y = Math.floor(y);
  if (x < 0 || y < 0 || x >= image.w || y >= image.h) return;
  const i = (y * image.w + x) * 4;
  const t = alpha / 255;
  for (let k = 0; k < 3; k++) image.px[i + k] = Math.round(image.px[i + k] * (1 - t) + colour[k] * t);
  image.px[i + 3] = Math.max(image.px[i + 3], alpha);
}
const alphaAt = (image, x, y) => (x < 0 || y < 0 || x >= image.w || y >= image.h ? 0 : image.px[(y * image.w + x) * 4 + 3]);
function over(target, layer) {
  for (let y = 0; y < layer.h; y++)
    for (let x = 0; x < layer.w; x++) {
      const i = (y * layer.w + x) * 4;
      if (layer.px[i + 3]) put(target, x, y, [layer.px[i], layer.px[i + 1], layer.px[i + 2]], layer.px[i + 3]);
    }
}
// A dark one-pixel outline round everything opaque in a layer, so it reads at small sizes.
function outline(layer, colour) {
  const result = canvas(layer.w, layer.h);
  for (let y = 0; y < layer.h; y++)
    for (let x = 0; x < layer.w; x++)
      if (!alphaAt(layer, x, y) && (alphaAt(layer, x - 1, y) || alphaAt(layer, x + 1, y) || alphaAt(layer, x, y - 1) || alphaAt(layer, x, y + 1)))
        put(result, x, y, colour);
  over(result, layer);
  return result;
}
function shadow(layer, dx, dy, alpha) {
  const result = canvas(layer.w, layer.h);
  for (let y = 0; y < layer.h; y++) for (let x = 0; x < layer.w; x++) if (alphaAt(layer, x - dx, y - dy)) put(result, x, y, OUTLINE, alpha);
  return result;
}
function noise(x, y, seed = 0) {
  let h = (Math.imul(x, 374761393) + Math.imul(y, 668265263) + Math.imul(seed, 1442695041)) | 0;
  h = Math.imul(h ^ (h >>> 13), 1274126177);
  return ((h ^ (h >>> 16)) >>> 0) / 4294967296;
}
const rampAt = (colours, t) => colours[Math.round(clamp(t) * (colours.length - 1))];
const BAYER = [[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]].map((row) => row.map((v) => (v + 0.5) / 16));
// Banded, dithered gradient: stops are [position 0..1, colour]; position(x, y) picks where a pixel falls.
function gradient(image, stops, position, steps) {
  for (let y = 0; y < image.h; y++)
    for (let x = 0; x < image.w; x++) {
      const p = clamp(position(x, y));
      let s = 0;
      while (s < stops.length - 2 && p > stops[s + 1][0]) s++;
      const [p0, c0] = stops[s];
      const [p1, c1] = stops[s + 1];
      const t = clamp((p - p0) / (p1 - p0 || 1));
      put(image, x, y, mix(c0, c1, Math.min(1, Math.floor(t * steps + BAYER[y & 3][x & 3]) / steps)));
    }
}
function fade(image, amount, desaturate, haze) {
  for (let i = 0; i < image.px.length; i += 4) {
    const c = [image.px[i], image.px[i + 1], image.px[i + 2]];
    const grey = Math.round(0.3 * c[0] + 0.59 * c[1] + 0.11 * c[2]);
    image.px.set(mix(mix(c, [grey, grey, grey], desaturate), haze, amount), i);
  }
}
const LIGHT = (() => {
  const v = [-0.5, -0.75, 0.45];
  const length = Math.hypot(...v);
  return v.map((c) => c / length);
})();

// The mod's own colours (generate_nuke_textures.mjs) where it has them.
const YELLOW = ["#5e4813", "#8a6c1f", "#a8862a", "#c8a235", "#d9b445", "#ecd06a"].map(hex);
const INK = hex("#181714");
const STEEL_DARK = hex("#1e2124");
const GREY = ["#2e2a33", "#4a4550", "#6b6670", "#8f8a90", "#b4afb0", "#d6d1cc", "#efebe3"].map(hex);
const FIRE = ["#4a120c", "#8f2412", "#cf4317", "#ef7326", "#ffaa40", "#ffd978", "#fff3c2"].map(hex);
const OUTLINE = hex("#0f0c14");

// ---------- the scene behind the badge ----------
function duskSky(image, horizon) {
  gradient(image, [[0, hex("#11152c")], [0.45, hex("#2a2850")], [0.78, hex("#6a3552")], [1, hex("#d0602c")]], (x, y) => y / horizon, 6);
  for (let y = 0; y < horizon * 0.5; y++)
    for (let x = 0; x < SIZE; x++) if (noise(x, y, 11) > 0.988) put(image, x, y, noise(x, y, 12) > 0.5 ? hex("#e6e9ff") : hex("#8d93c4"));
}
function burningTreeline(image, top, centreX) {
  const greens = ["#1b3618", "#24481f", "#2f5e28", "#3f7a32"].map(hex);
  for (let x = 0; x < SIZE; x++) {
    const block = Math.floor(x / 3);
    const h = top + Math.round(noise(block, 0, 21) * 2);
    for (let y = h; y < SIZE; y++) {
      const shade = y === h ? 3 : y === h + 1 ? 2 : 1;
      put(image, x, y, greens[shade - (noise(x, y, 22) > 0.8 ? 1 : 0)]);
    }
    // Trees on the ridge, the ones near the blast alight.
    if (noise(block, 1, 23) > 0.45) {
      for (let y = h - 3; y < h; y++) put(image, x, y, noise(x, y, 24) > 0.5 ? hex("#1f4a1c") : hex("#2a5f25"));
      if (Math.abs(x - centreX) < 22 && noise(x, h, 25) > 0.6) put(image, x, h - 3 - (noise(x, h, 26) > 0.5 ? 1 : 0), FIRE[noise(x, h, 27) > 0.5 ? 4 : 5]);
    }
  }
}
// The cloud is puffs drawn back to front, each lit from the upper left like the in-game ones.
function puffs(layer, list) {
  list.forEach((p, n) => {
    for (let y = Math.floor(p.y - p.r); y <= Math.ceil(p.y + p.r); y++)
      for (let x = Math.floor(p.x - p.r); x <= Math.ceil(p.x + p.r); x++) {
        const dx = x + 0.5 - p.x, dy = y + 0.5 - p.y, d = Math.hypot(dx, dy);
        if (d > p.r) continue;
        const nx = dx / p.r, ny = dy / p.r, nz = Math.sqrt(Math.max(0, 1 - nx * nx - ny * ny));
        let t = 0.12 + 0.82 * Math.max(0, nx * LIGHT[0] + ny * LIGHT[1] + nz * LIGHT[2]) + (noise(x, y, n) - 0.5) * 0.12;
        if (d > p.r - 1.1) t += dx + dy < 0 ? 0.18 : -0.22; // light rim upper left, shadow lower right
        put(layer, x, y, mix(rampAt(GREY, t * p.dim), rampAt(FIRE, t), p.fire));
      }
  });
}
function mushroomCloud(centreX, top, scale) {
  const layer = canvas();
  const P = (x, y, r, fire = 0, dim = 1) => ({ x: centreX + x * scale, y: top + y * scale, r: r * scale, fire, dim });
  const stem = [P(0, 20, 4.2, 0.05), P(-1, 24, 4.4, 0.1), P(1, 28, 4.5, 0.2), P(0, 32, 4.8, 0.35), P(-1, 36, 5, 0.55), P(1, 39, 5, 0.75)];
  const cap = [
    P(-6, 4, 5, 0, 0.8), P(6, 4, 5, 0, 0.8), P(0, 3, 6, 0, 0.85),
    P(-13, 8, 5), P(13, 8, 5), P(-7, 7, 6), P(7, 7, 6), P(0, 8, 7),
    P(-16, 12, 4.5, 0.12), P(16, 12, 4.5, 0.12), P(-10, 12, 5.5, 0.08), P(10, 12, 5.5, 0.08), P(0, 13, 6, 0.1),
    P(-5, 15, 4.5, 0.28), P(5, 15, 4.5, 0.28),
  ];
  const base = [P(-6, 44, 4.5, 1), P(6, 44, 4.5, 1), P(0, 45, 5, 1), P(-10, 47, 3.2, 0.95), P(10, 47, 3.2, 0.95)];
  puffs(layer, [...stem, ...cap, ...base]);
  return outline(layer, OUTLINE);
}

// ---------- the badge: the trefoil of the mod's signs, blade up, black on yellow ----------
function trefoil(dx, dy, r) {
  const d = Math.hypot(dx, dy);
  if (d <= Math.max(3.2, r * 0.19)) return true;
  if (d < r * 0.3 || d > r) return false;
  const angle = (Math.atan2(dy, dx) * 180) / Math.PI;
  return [-90, 30, 150].some((c) => Math.abs(((angle - c + 540) % 360) - 180) <= 30);
}
function badge(centreX, centreY, r) {
  const layer = canvas();
  for (let y = 0; y < SIZE; y++)
    for (let x = 0; x < SIZE; x++) {
      const dx = x + 0.5 - centreX, dy = y + 0.5 - centreY, d = Math.hypot(dx, dy);
      if (d > r) continue;
      const lit = 0.55 - (dx / r) * 0.22 - (dy / r) * 0.3 + (noise(x, y, 31) - 0.5) * 0.14;
      if (d > r - 1.6) put(layer, x, y, INK);
      else if (trefoil(dx, dy, r * 0.82)) put(layer, x, y, noise(x, y, 32) > 0.85 ? STEEL_DARK : INK);
      else put(layer, x, y, rampAt(YELLOW, lit + 0.1));
    }
  return outline(layer, OUTLINE);
}

function icon() {
  const image = canvas();
  duskSky(image, 54);
  burningTreeline(image, 53, 32);
  over(image, mushroomCloud(32, 5, 1.45));
  fade(image, 0.38, 0.35, hex("#1b1726"));
  const sign = badge(32, 32, 20);
  over(image, shadow(sign, 1, 2, 150));
  over(image, sign);
  return image;
}

function upscale(image, k) {
  const result = canvas(image.w * k, image.h * k);
  for (let y = 0; y < result.h; y++)
    for (let x = 0; x < result.w; x++) {
      const i = (Math.floor(y / k) * image.w + Math.floor(x / k)) * 4;
      result.px.set(image.px.subarray(i, i + 4), (y * result.w + x) * 4);
    }
  return result;
}

const image = icon();
for (const { path, scale } of outputs) {
  mkdirSync(resolve(path, ".."), { recursive: true });
  writeFileSync(path, encodePng(upscale(image, scale)));
  console.log(`wrote ${path} (${SIZE * scale}x${SIZE * scale})`);
}
