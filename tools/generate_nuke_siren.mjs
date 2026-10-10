import { spawnSync } from "node:child_process";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";

const sampleRate = 22050;
const durationSeconds = 10;
const audio = Buffer.alloc(sampleRate * durationSeconds * 2);
let phase = 0;

for (let sample = 0; sample < sampleRate * durationSeconds; sample++) {
  const time = sample / sampleRate;
  // A slowly sweeping, two-tone electronic warning instead of repeated one-shot beeps.
  const sweep = (1 - Math.cos(2 * Math.PI * time / 2.5)) / 2;
  const frequency = 390 + 260 * sweep;
  phase += 2 * Math.PI * frequency / sampleRate;
  const fade = Math.min(1, time / 0.04, (durationSeconds - time) / 0.09);
  const tone = (Math.sin(phase) + 0.18 * Math.sin(2 * phase)) * (0.20 * fade);
  audio.writeInt16LE(Math.round(Math.max(-1, Math.min(1, tone)) * 32767), sample * 2);
}

const destination = resolve("src/main/resources/assets/ultrasplosive/sounds/nuke_siren.ogg");
mkdirSync(resolve("src/main/resources/assets/ultrasplosive/sounds"), { recursive: true });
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
