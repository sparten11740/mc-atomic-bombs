import { encodeOgg } from "./ffmpeg.mjs";
import { SIREN_RECORDING } from "./paths.mjs";

// Public-domain field recording of a civil defense siren credited in AUDIO_CREDITS.md. The fuse is ten
// seconds, so the clip is the siren's spin-up from standstill through its first full wail: pitch and volume
// climb from nothing as the motor comes up to speed, then waver for the rest of the fuse.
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
encodeOgg("nuke_siren", ["-i", SIREN_RECORDING, "-af", filters, "-ar", "44100", "-ac", "1"], { quality: 4 });
