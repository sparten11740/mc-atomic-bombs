import { encodeOgg } from "./ffmpeg.mjs";
import { EXPLOSION_RECORDING, EXPLOSION_RECORDING_RATE } from "./paths.mjs";

// CC0 Hollywood sound-effects library recording credited in AUDIO_CREDITS.md: a huge explosion with a long
// natural decay. Processing slows it slightly for weight, lifts the low end, evens out the decay with gentle
// compression and trims the tape tail so the clip ends about 14 s after the hit.
const filters = [
  // The 48 kHz tape played at 90% of its rate: ~11% slower and a little over a semitone lower.
  `asetrate=${Math.round(EXPLOSION_RECORDING_RATE * 0.9)}`,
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
encodeOgg("nuke_blast", ["-i", EXPLOSION_RECORDING, "-af", filters, "-ar", "44100", "-ac", "1"], { quality: 4 });
