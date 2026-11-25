import { spawnSync } from "node:child_process";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";
import { SOUNDS_DIR } from "./paths.mjs";

// The audio scripts' encoders: FFmpeg (FFMPEG_PATH, else on PATH) decodes and filters, and oggenc (OGGENC_PATH, else
// on PATH) writes the Vorbis files.

/** Room for a whole clip on a pipe; spawnSync's default holds about a megabyte. */
const MAX_PIPE_BYTES = 1 << 30;

/** Runs a tool with `args`, `input` (a Buffer) on its stdin if given; returns its stdout, or throws with its errors. */
function run(tool, args, { input, label }) {
  const result = spawnSync(tool, args, { input, maxBuffer: MAX_PIPE_BYTES });
  if (result.error || result.status !== 0) {
    throw new Error(`${label} failed: ${result.error?.message ?? result.stderr.toString()}`);
  }
  return result.stdout;
}

/**
 * Encodes `sounds/<name>.ogg` at a Vorbis quality: FFmpeg turns `sourceArgs` (the input, and any filters and output
 * format) into WAV, and oggenc encodes it with a fixed stream serial, so the same audio and oggenc always give the same
 * bytes. Returns the file written.
 */
export function encodeOgg(name, sourceArgs, { quality, input } = {}) {
  mkdirSync(SOUNDS_DIR, { recursive: true });
  const destination = resolve(SOUNDS_DIR, `${name}.ogg`);
  const decode = ["-hide_banner", "-loglevel", "error", ...sourceArgs, "-f", "wav", "-fflags", "+bitexact", "pipe:1"];
  const wav = run(process.env.FFMPEG_PATH || "ffmpeg", decode, { input, label: `FFmpeg decoding ${name}` });
  const encode = ["--quiet", "--ignorelength", "--serial", "1", "-q", String(quality), "-o", destination, "-"];
  run(process.env.OGGENC_PATH || "oggenc", encode, { input: wav, label: `oggenc encoding ${name}` });
  console.log(`Generated ${destination}`);
  return destination;
}

/** Encodes mono signed 16-bit PCM at `sampleRate` as `sounds/<name>.ogg`, at the synthesised sounds' quality. */
export function encodePcmOgg(name, pcm, sampleRate) {
  const sourceArgs = ["-f", "s16le", "-ar", String(sampleRate), "-ac", "1", "-i", "pipe:0"];
  return encodeOgg(name, sourceArgs, { quality: 3, input: pcm });
}
