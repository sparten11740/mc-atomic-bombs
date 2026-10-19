import { fileURLToPath } from "node:url";
import { spawnSync } from "node:child_process";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";

// Paths are relative to the mod's folder (the one holding src/ and tools/), wherever this is run from.
const MOD_ROOT = fileURLToPath(new URL("..", import.meta.url));

// Sundial's blast, from the same CC0 recording as nuke_blast (credited in AUDIO_CREDITS.md), about 40 s long:
//   Gnomon's crack, the recording slowed by a sixth;
//   Sundial a second later (SundialDetonation's SECONDARY_DELAY_TICKS), slowed by a third and much louder;
//   a third copy slowed to half speed under it, the ground still rolling long after the hit;
// then a long, dark echo tail and a heavy sub-bass lift, squeezed so the roll stays loud to the end.
const source = resolve(MOD_ROOT, "tools/audio/red-library-R09-52-huge-explosion-with-long-decay.flac");
const folder = resolve(MOD_ROOT, "src/main/resources/assets/ultrasplosive/sounds");
mkdirSync(folder, { recursive: true });
const destination = resolve(folder, "sundial_blast.ogg");
const encoder = process.env.FFMPEG_PATH || "ffmpeg";
const LENGTH = 40;

// One copy of the recording: played at a fraction of its speed (and pitch), starting a delay in, at a gain.
const layer = (input, label, speed, delayMs, gain) =>
  `[${input}]asetrate=${Math.round(48000 * speed)},aresample=44100,atrim=start=${(0.3 / speed).toFixed(2)},`
  + `asetpts=PTS-STARTPTS,adelay=${delayMs}:all=1,volume=${gain}[${label}]`;

const graph = [
  "[0:a]asplit=3[a][b][c]",
  layer("a", "gnomon", 0.83, 0, 0.7),
  layer("b", "sundial", 0.67, 1000, 1.0),
  layer("c", "roll", 0.5, 1600, 0.8),
  "[gnomon][sundial][roll]amix=inputs=3:normalize=0:duration=longest,"
    // Echoes off a whole landscape: long, dark and overlapping.
    + "aecho=0.8:0.6:900|1700|2900:0.45|0.35|0.25,"
    + "lowpass=f=5200,highpass=f=22,bass=g=9:f=70:w=0.7,"
    + "acompressor=threshold=0.15:ratio=4:attack=15:release=900:makeup=6,"
    + `alimiter=limit=0.97:level=0,atrim=end=${LENGTH},`
    + `afade=t=in:st=0:d=0.01,afade=t=out:st=${LENGTH - 9}:d=9[out]`,
].join(";");
const result = spawnSync(encoder, [
  "-hide_banner", "-loglevel", "error", "-y", "-i", source,
  "-filter_complex", graph, "-map", "[out]",
  "-ar", "44100", "-ac", "1", "-c:a", "libvorbis", "-q:a", "4", destination,
], { encoding: "utf8" });
if (result.error || result.status !== 0) {
  throw new Error(`FFmpeg encoding failed: ${result.error?.message ?? result.stderr}`);
}
console.log(`Generated ${destination} from ${source}`);
