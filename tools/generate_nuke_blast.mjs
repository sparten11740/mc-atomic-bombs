import { spawnSync } from "node:child_process";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";

// Public-domain field recording credited in AUDIO_CREDITS.md. Processing keeps
// the original impact while lowering its pitch and extending its decay.
const source = resolve("tools/audio/explosion-LS100155.ogg");
const folder = resolve("src/main/resources/assets/ultrasplosive/sounds");
mkdirSync(folder, { recursive: true });
const destination = resolve(folder, "nuke_blast.ogg");
const encoder = process.env.FFMPEG_PATH || "ffmpeg";
const result = spawnSync(encoder, [
  "-hide_banner", "-loglevel", "error", "-y", "-i", source,
  "-af", "asetrate=35280,aresample=44100,highpass=f=35,bass=g=6:f=110,aecho=0.8:0.6:130|300|620|930:0.45|0.25|0.13|0.07,acompressor=threshold=0.06:ratio=5:attack=4:release=260:makeup=8,alimiter=limit=0.94:level=0,afade=t=out:st=2.35:d=0.6",
  "-ar", "44100", "-ac", "1", "-c:a", "libvorbis", "-q:a", "4", destination,
], { encoding: "utf8" });
if (result.error || result.status !== 0) {
  throw new Error(`FFmpeg encoding failed: ${result.error?.message ?? result.stderr}`);
}
console.log(`Generated ${destination} from ${source}`);
