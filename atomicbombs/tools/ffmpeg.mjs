import { spawnSync } from "node:child_process";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";
import { SOUNDS_DIR } from "./paths.mjs";

// FFmpeg as the audio scripts use it: found as FFMPEG_PATH, else on PATH, and encoding Vorbis bit-exactly.

/** Runs FFmpeg with `args`, `input` (a Buffer) on its stdin if given; throws with FFmpeg's errors if it fails. */
export function runFfmpeg(args, { input, label = "FFmpeg" } = {}) {
  const encoder = process.env.FFMPEG_PATH || "ffmpeg";
  const result = spawnSync(encoder, ["-hide_banner", "-loglevel", "error", "-y", ...args], { input });
  if (result.error || result.status !== 0) {
    throw new Error(`${label} failed: ${result.error?.message ?? result.stderr.toString()}`);
  }
}

/**
 * Encodes `sounds/<name>.ogg` with libvorbis at a quality from `sourceArgs`, the input (and any filters and output
 * format) FFmpeg is given ahead of the encoder. Bit-exact, so the file carries no random stream serial or version
 * string and the same audio always gives the same bytes. Returns the file written.
 */
export function encodeOgg(name, sourceArgs, { quality, input } = {}) {
  mkdirSync(SOUNDS_DIR, { recursive: true });
  const destination = resolve(SOUNDS_DIR, `${name}.ogg`);
  runFfmpeg([
    ...sourceArgs,
    "-c:a", "libvorbis", "-q:a", String(quality), "-fflags", "+bitexact", "-flags:a", "+bitexact", destination,
  ], { input, label: `FFmpeg encoding ${name}` });
  console.log(`Generated ${destination}`);
  return destination;
}

/** Encodes mono signed 16-bit PCM at `sampleRate` as `sounds/<name>.ogg`, at the synthesised sounds' quality. */
export function encodePcmOgg(name, pcm, sampleRate) {
  const sourceArgs = ["-f", "s16le", "-ar", String(sampleRate), "-ac", "1", "-i", "pipe:0"];
  return encodeOgg(name, sourceArgs, { quality: 3, input: pcm });
}
