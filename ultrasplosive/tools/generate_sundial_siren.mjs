import { fileURLToPath } from "node:url";
import { spawnSync } from "node:child_process";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";

// Paths are relative to the mod's folder (the one holding src/ and tools/), wherever this is run from.
const MOD_ROOT = fileURLToPath(new URL("..", import.meta.url));

// Sundial's siren, from the same civil defense recording as the Fat Man's (see AUDIO_CREDITS.md), made worse: the
// steady wail is pitched down and doubled against a detuned copy so the two beat against each other, it pulses
// with a fast tremolo, a two-tone square-wave klaxon alternates underneath, and the lot is driven into soft
// clipping. 20 seconds; SundialBlockEntity starts it again each time it ends, over the minute's countdown.
const source = resolve(MOD_ROOT, "tools/audio/civil-defense-siren-waver.ogg");
const folder = resolve(MOD_ROOT, "src/main/resources/assets/ultrasplosive/sounds");
mkdirSync(folder, { recursive: true });
const destination = resolve(folder, "sundial_siren.ogg");
const encoder = process.env.FFMPEG_PATH || "ffmpeg";
const RATE = 44100;
const LENGTH = 20;
// One filter chain per line; the graph joins them with ";".
const graph = [
  // The siren at full wail (well after its spin-up), 20 s of it, cleaned of wind rumble.
  `[0:a]atrim=start=14:end=${14 + LENGTH},asetpts=PTS-STARTPTS,highpass=f=70,aresample=${RATE},asplit=2[a][b]`,
  // One copy a fifth lower, the other a little lower still and slightly late: they beat and grind.
  `[a]asetrate=${RATE}*0.75,aresample=${RATE},tremolo=f=7:d=0.6[low]`,
  `[b]asetrate=${RATE}*0.71,aresample=${RATE},adelay=180,tremolo=f=5.5:d=0.5[lower]`,
  // The klaxon: a square wave alternating between two tones twice a second.
  `aevalsrc='0.35*sgn(sin(2*PI*t*if(lt(mod(t,1),0.5),196,147)))':s=${RATE}:d=${LENGTH},lowpass=f=1800[klaxon]`,
  // Mixed, driven into soft clipping, then held under full scale.
  `[low][lower][klaxon]amix=inputs=3:weights=1 0.8 0.6:normalize=0,atrim=end=${LENGTH},volume=2.2,asoftclip=type=atan:threshold=0.6,`
    + "acompressor=threshold=0.2:ratio=4:attack=10:release=300:makeup=2,alimiter=limit=0.95:level=0,"
    + `afade=t=in:st=0:d=0.3,afade=t=out:st=${LENGTH - 0.4}:d=0.4[out]`,
].join(";");
const result = spawnSync(encoder, [
  "-hide_banner", "-loglevel", "error", "-y", "-i", source,
  "-filter_complex", graph, "-map", "[out]",
  "-ar", String(RATE), "-ac", "1", "-c:a", "libvorbis", "-q:a", "4", destination,
], { encoding: "utf8" });
if (result.error || result.status !== 0) {
  throw new Error(`FFmpeg encoding failed: ${result.error?.message ?? result.stderr}\n${graph}`);
}
console.log(`Generated ${destination} from ${source}`);
