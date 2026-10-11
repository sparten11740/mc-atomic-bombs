import { fileURLToPath } from "node:url";
import { spawnSync } from "node:child_process";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";

// Paths are relative to the mod's folder (the one holding src/ and tools/), wherever this is run from.
const MOD_ROOT = fileURLToPath(new URL("..", import.meta.url));

// Public-domain field recording of a civil defense siren credited in AUDIO_CREDITS.md. The fuse is ten
// seconds, so the clip is the siren's spin-up from standstill through its first full wail: pitch and volume
// climb from nothing as the motor comes up to speed, then waver for the rest of the fuse.
const source = resolve(MOD_ROOT, "tools/audio/civil-defense-siren-waver.ogg");
const folder = resolve(MOD_ROOT, "src/main/resources/assets/ultrasplosive/sounds");
mkdirSync(folder, { recursive: true });
const destination = resolve(folder, "nuke_siren.ogg");
const encoder = process.env.FFMPEG_PATH || "ffmpeg";
const filters = [
  // The motor starts at ~1.9 s in the recording.
  "atrim=start=1.8:end=11.8",
  "asetpts=PTS-STARTPTS",
  // Strip wind rumble and tame the loud peaks so the quiet spin-up is still audible at fuse range.
  "highpass=f=70",
  "acompressor=threshold=0.08:ratio=3:attack=15:release=400:makeup=9",
  "alimiter=limit=0.95:level=0",
  "afade=t=in:st=0:d=0.02",
  "afade=t=out:st=9.5:d=0.5",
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
