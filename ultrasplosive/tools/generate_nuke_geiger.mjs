import { fileURLToPath } from "node:url";
import { spawnSync } from "node:child_process";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";

// Paths are relative to the mod's folder (the one holding src/ and tools/), wherever this is run from.
const MOD_ROOT = fileURLToPath(new URL("..", import.meta.url));

// A few seconds of Geiger counter clicks: random (Poisson-spaced) sharp impulses with a short metallic ring.
// The server re-plays this clip to players inside the fallout zone; because the click pattern is random, the
// clip boundaries are inaudible even though the file is not a seamless loop.
const sampleRate = 22050;
const durationSeconds = 3;
const totalSamples = sampleRate * durationSeconds;
const clicksPerSecond = 11;
const mixed = new Float64Array(totalSamples);

// Deterministic generator so the asset is reproducible.
let seed = 0x6e756b65;
function random() {
  seed = (seed + 0x6d2b79f5) | 0;
  let value = Math.imul(seed ^ (seed >>> 15), 1 | seed);
  value = (value + Math.imul(value ^ (value >>> 7), 61 | value)) ^ value;
  return ((value ^ (value >>> 14)) >>> 0) / 4294967296;
}

function addClick(startSample, amplitude) {
  const ring = 2800 + random() * 1200;
  const length = Math.floor(sampleRate * 0.006);
  for (let i = 0; i < length && startSample + i < totalSamples; i++) {
    const t = i / sampleRate;
    const envelope = Math.exp(-t / 0.0009);
    const noise = (random() * 2 - 1) * 0.55;
    const tone = Math.sin(2 * Math.PI * ring * t) * 0.75;
    mixed[startSample + i] += amplitude * envelope * (noise + tone);
  }
}

let time = 0.02;
while (time < durationSeconds - 0.01) {
  addClick(Math.floor(time * sampleRate), 0.45 + random() * 0.55);
  // Occasional tight bursts, as a real counter clusters its counts.
  if (random() < 0.18) {
    time += 0.012 + random() * 0.02;
  } else {
    time += -Math.log(1 - random()) / clicksPerSecond;
  }
}

const audio = Buffer.alloc(totalSamples * 2);
for (let i = 0; i < totalSamples; i++) {
  // A whisper of static so the gaps between clicks are not digital silence.
  const sample = mixed[i] + (random() * 2 - 1) * 0.004;
  audio.writeInt16LE(Math.round(Math.max(-1, Math.min(1, sample)) * 32767), i * 2);
}

const folder = resolve(MOD_ROOT, "src/main/resources/assets/ultrasplosive/sounds");
mkdirSync(folder, { recursive: true });
const destination = resolve(folder, "nuke_geiger.ogg");
const encoder = process.env.FFMPEG_PATH || "ffmpeg";
const result = spawnSync(encoder, [
  "-hide_banner", "-loglevel", "error", "-y",
  "-f", "s16le", "-ar", String(sampleRate), "-ac", "1", "-i", "pipe:0",
  "-c:a", "libvorbis", "-q:a", "3", destination,
], { input: audio });
if (result.error || result.status !== 0) {
  throw new Error(`FFmpeg encoding failed: ${result.error?.message ?? result.stderr.toString()}`);
}
console.log(`Generated ${destination}`);
