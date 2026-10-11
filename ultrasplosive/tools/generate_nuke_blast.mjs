import { fileURLToPath } from "node:url";
import { spawnSync } from "node:child_process";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";

// Paths are relative to the mod's folder (the one holding src/ and tools/), wherever this is run from.
const MOD_ROOT = fileURLToPath(new URL("..", import.meta.url));

// CC0 Hollywood sound-effects library recording credited in AUDIO_CREDITS.md: a huge explosion with a long
// natural decay. Processing slows it slightly for weight, lifts the low end, evens out the decay with gentle
// compression and trims the tape tail so the clip ends about 14 s after the hit.
const source = resolve(MOD_ROOT, "tools/audio/red-library-R09-52-huge-explosion-with-long-decay.flac");
const folder = resolve(MOD_ROOT, "src/main/resources/assets/ultrasplosive/sounds");
mkdirSync(folder, { recursive: true });
const destination = resolve(folder, "nuke_blast.ogg");
const encoder = process.env.FFMPEG_PATH || "ffmpeg";
const filters = [
  // 48 kHz tape played at 43.2 kHz: ~11% slower and a little over a semitone lower.
  "asetrate=43200",
  "aresample=44100",
  // The hit sits ~0.38 s in after slowing; keep a hair of pre-roll so the attack is not clipped.
  "atrim=start=0.33:end=14.6",
  "asetpts=PTS-STARTPTS",
  "highpass=f=28",
  "bass=g=5:f=90:w=0.6",
  // Gentle: enough to keep the rumble present, not so much that the initial crack stops standing out.
  "acompressor=threshold=0.3:ratio=2:attack=10:release=400:makeup=4",
  "alimiter=limit=0.95:level=0",
  "afade=t=in:st=0:d=0.01",
  "afade=t=out:st=11.6:d=2.6",
].join(",");
const result = spawnSync(encoder, [
  "-hide_banner", "-loglevel", "error", "-y", "-i", source,
  "-af", filters,
  "-ar", "44100", "-ac", "1", "-c:a", "libvorbis", "-q:a", "4", destination,
], { encoding: "utf8" });
if (result.error || result.status !== 0) {
  throw new Error(`FFmpeg encoding failed: ${result.error?.message ?? result.stderr}`);
}
console.log(`Generated ${destination} from ${source}`);
