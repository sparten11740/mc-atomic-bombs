import { fileURLToPath } from "node:url";
import { spawnSync } from "node:child_process";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";

// Paths are relative to the mod's folder (the one holding src/ and tools/), wherever this is run from.
const MOD_ROOT = fileURLToPath(new URL("..", import.meta.url));

// Run from anywhere: node ultrasplosive/tools/generate_nuke_ambience.mjs
// Synthesizes four clips, no recordings involved:
//   nuke_wind.ogg     the blast wind roaring past a player as the dust wall reaches them (3.5 s)
//   nuke_rumble.ogg   the long low rumble that arrives seconds after the flash for distant observers (9 s)
//   nuke_tinnitus.ogg the ringing in the ears after a close blast (7 s)
//   winter_wind.ogg   the endless wind of Sundial's nuclear winter, a seamless loop (16 s)

const sampleRate = 22050;
const folder = resolve(MOD_ROOT, "src/main/resources/assets/ultrasplosive/sounds");
mkdirSync(folder, { recursive: true });

let seed = 0x6e756b65;
function random() {
  seed = (seed + 0x6d2b79f5) | 0;
  let value = Math.imul(seed ^ (seed >>> 15), 1 | seed);
  value = (value + Math.imul(value ^ (value >>> 7), 61 | value)) ^ value;
  return ((value ^ (value >>> 14)) >>> 0) / 4294967296;
}
const noise = () => random() * 2 - 1;

/** One-pole low-pass whose cutoff can change per sample; crude but exactly right for a wind sweep. */
function lowPass() {
  let state = 0;
  return (input, cutoff) => {
    const alpha = 1 - Math.exp((-2 * Math.PI * cutoff) / sampleRate);
    state += alpha * (input - state);
    return state;
  };
}
function highPass() {
  let previousInput = 0;
  let state = 0;
  return (input, cutoff) => {
    const alpha = Math.exp((-2 * Math.PI * cutoff) / sampleRate);
    state = alpha * (state + input - previousInput);
    previousInput = input;
    return state;
  };
}

/** Renders a clip by calling `sample(time)` per sample, then peak-normalizes to -1 dB. */
function render(durationSeconds, sample) {
  const total = Math.floor(sampleRate * durationSeconds);
  const samples = new Float64Array(total);
  let peak = 0;
  for (let i = 0; i < total; i++) {
    samples[i] = sample(i / sampleRate);
    peak = Math.max(peak, Math.abs(samples[i]));
  }
  const gain = peak > 0 ? 0.9 / peak : 1;
  const buffer = Buffer.alloc(total * 2);
  for (let i = 0; i < total; i++) {
    buffer.writeInt16LE(Math.round(Math.max(-1, Math.min(1, samples[i] * gain)) * 32767), i * 2);
  }
  return buffer;
}

function encode(name, audio) {
  const destination = resolve(folder, `${name}.ogg`);
  const encoder = process.env.FFMPEG_PATH || "ffmpeg";
  const result = spawnSync(encoder, [
    "-hide_banner", "-loglevel", "error", "-y",
    "-f", "s16le", "-ar", String(sampleRate), "-ac", "1", "-i", "pipe:0",
    "-c:a", "libvorbis", "-q:a", "3", destination,
  ], { input: audio });
  if (result.error || result.status !== 0) {
    throw new Error(`FFmpeg encoding failed for ${name}: ${result.error?.message ?? result.stderr.toString()}`);
  }
  console.log(`Generated ${destination}`);
}

// Wind: band-limited noise whose brightness rises as the front arrives and falls as it passes, with a slow
// flutter so it does not sound like a steady hiss.
{
  const duration = 3.5;
  const low = lowPass();
  const high = highPass();
  encode("nuke_wind", render(duration, time => {
    const t = time / duration;
    const envelope = Math.pow(Math.sin(Math.PI * Math.min(1, t * 1.15)), 0.7) * (t < 0.87 ? 1 : (1 - t) / 0.13);
    const flutter = 1 + 0.25 * Math.sin(time * 9.1) * Math.sin(time * 2.3);
    const cutoff = 250 + 1400 * Math.sin(Math.PI * t) * flutter;
    return high(low(noise(), cutoff), 90) * envelope * 2.5;
  }));
}

// Rumble: brown noise (integrated white) kept below ~90 Hz, a wandering sub-bass tone underneath, and a swell
// that takes a second and a half to arrive and the rest of the clip to fade, with the odd distant crack.
{
  const duration = 9;
  let brown = 0;
  const low = lowPass();
  const high = highPass();
  let phase = 0;
  encode("nuke_rumble", render(duration, time => {
    const t = time / duration;
    brown = Math.max(-1, Math.min(1, brown + noise() * 0.08));
    const envelope = Math.min(1, time / 1.5) * Math.pow(1 - t, 1.6);
    const wobble = 32 + 14 * Math.sin(time * 0.8) + 6 * Math.sin(time * 3.7);
    phase += (2 * Math.PI * wobble) / sampleRate;
    const sub = Math.sin(phase) * 0.45;
    const body = high(low(brown, 90), 20) * 3.0;
    const crackle = random() < 0.0008 ? noise() * 0.6 : 0;
    return (body + sub + crackle) * envelope;
  }));
}

// Tinnitus: a thin high ring that is loud at once and dies away exponentially, with a faint beating partner.
{
  const duration = 7;
  encode("nuke_tinnitus", render(duration, time => {
    const envelope = Math.exp(-time * 0.55) * Math.min(1, time / 0.02);
    const tone = Math.sin(2 * Math.PI * 3900 * time) * 0.8 + Math.sin(2 * Math.PI * 3906 * time) * 0.25;
    return tone * envelope;
  }));
}

// Winter wind: the endless gale of Sundial's nuclear winter, a 16 s loop. Low, howling noise whose gusts swell and
// fade on cycles that divide the loop's length, and a whistle drifting in pitch above it. The loop's last two seconds
// are rendered on and cross-faded into its first two, so it repeats without a seam.
{
  const duration = 16;
  const overlap = 2;
  const low = lowPass();
  const high = highPass();
  const whistleBand = lowPass();
  const whistleHigh = highPass();
  const cycle = k => time => Math.sin((2 * Math.PI * k * time) / duration);
  const [slow, gust, flutter] = [cycle(1), cycle(3), cycle(7)];
  const total = Math.floor(sampleRate * (duration + overlap));
  const raw = new Float64Array(total);
  for (let i = 0; i < total; i++) {
    const time = i / sampleRate;
    const strength = 0.55 + 0.25 * slow(time) + 0.2 * gust(time) * (0.6 + 0.4 * flutter(time));
    const roar = high(low(noise(), 180 + 420 * strength), 40) * strength;
    const whistleCutoff = 700 + 500 * (0.5 + 0.5 * gust(time + 1.3));
    const whistle = whistleHigh(whistleBand(noise(), whistleCutoff), whistleCutoff * 0.8) * Math.max(0, strength - 0.55) * 1.5;
    raw[i] = roar * 2.2 + whistle;
  }
  const looped = Math.floor(sampleRate * duration);
  const fade = Math.floor(sampleRate * overlap);
  encode("winter_wind", render(duration, time => {
    const i = Math.floor(time * sampleRate);
    if (i >= fade) {
      return raw[i];
    }
    const t = i / fade;
    return raw[i] * Math.sqrt(t) + raw[looped + i] * Math.sqrt(1 - t);
  }));
}
