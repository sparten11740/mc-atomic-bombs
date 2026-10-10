import { spawnSync } from "node:child_process";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";

const sampleRate = 22050;
const durationSeconds = 3.8;
const audio = Buffer.alloc(Math.ceil(sampleRate * durationSeconds) * 2);
const cracks = [0, 0.065, 0.16, 0.38, 0.71, 1.15];
let seed = 0xFA7A7A;
let rumble = 0;
let phase = 0;

for (let sample = 0; sample < audio.length / 2; sample++) {
  const time = sample / sampleRate;
  seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0;
  const noise = (seed / 0xffffffff) * 2 - 1;
  rumble = rumble * 0.96 + noise * 0.04;
  phase += 2 * Math.PI * (38 + 105 * Math.exp(-time * 4)) / sampleRate;

  let crack = 0;
  for (const moment of cracks) {
    const elapsed = time - moment;
    if (elapsed >= 0) {
      crack += noise * Math.exp(-elapsed * 28) * (moment === 0 ? 1 : 0.65);
    }
  }
  const envelope = Math.min(1, time / 0.003, (durationSeconds - time) / 0.06);
  const bass = (Math.sin(phase) * 0.32 + rumble * 1.8) * Math.exp(-time * 1.2);
  const blast = Math.tanh((bass + crack * 0.58 + noise * 0.08 * Math.exp(-time * 2.4)) * 1.6) * envelope;
  audio.writeInt16LE(Math.round(Math.max(-1, Math.min(1, blast)) * 32767), sample * 2);
}

const folder = resolve("src/main/resources/assets/ultrasplosive/sounds");
mkdirSync(folder, { recursive: true });
const destination = resolve(folder, "nuke_blast.ogg");
const encoder = process.env.FFMPEG_PATH || "ffmpeg";
const result = spawnSync(encoder, [
  "-hide_banner", "-loglevel", "error", "-y",
  "-f", "s16le", "-ar", String(sampleRate), "-ac", "1", "-i", "pipe:0",
  "-c:a", "libvorbis", "-q:a", "4", destination,
], { input: audio });
if (result.error || result.status !== 0) {
  throw new Error(`FFmpeg encoding failed: ${result.error?.message ?? result.stderr.toString()}`);
}
console.log(`Generated ${destination}`);
