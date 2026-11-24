// What the synthesised sounds (and the textures' noise) are made of: a seeded random source, one-pole filters, and
// rendering a clip to signed 16-bit PCM for FFmpeg.

/**
 * A seeded random source (mulberry32): numbers in 0..1, the same run of them for the same seed, so generated assets
 * come out identical every time.
 */
export function seededRandom(seed) {
  let state = seed | 0;
  return () => {
    state = (state + 0x6d2b79f5) | 0;
    let value = Math.imul(state ^ (state >>> 15), 1 | state);
    value = (value + Math.imul(value ^ (value >>> 7), 61 | value)) ^ value;
    return ((value ^ (value >>> 14)) >>> 0) / 4294967296;
  };
}

/** White noise in -1..1 drawn from a random source. */
export function whiteNoise(random) {
  return () => random() * 2 - 1;
}

/** A one-pole low-pass at a sample rate whose cutoff can change per sample; crude but exactly right for a sweep. */
export function lowPass(sampleRate) {
  let state = 0;
  return (input, cutoff) => {
    const alpha = 1 - Math.exp((-2 * Math.PI * cutoff) / sampleRate);
    state += alpha * (input - state);
    return state;
  };
}

/** A one-pole high-pass at a sample rate whose cutoff can change per sample. */
export function highPass(sampleRate) {
  let previousInput = 0;
  let state = 0;
  return (input, cutoff) => {
    const alpha = Math.exp((-2 * Math.PI * cutoff) / sampleRate);
    state = alpha * (state + input - previousInput);
    previousInput = input;
    return state;
  };
}

/** Float samples (times `gain`) as signed 16-bit little-endian PCM, clipped to -1..1. */
export function toPcm16(samples, gain = 1) {
  const buffer = Buffer.alloc(samples.length * 2);
  for (let i = 0; i < samples.length; i++) {
    buffer.writeInt16LE(Math.round(Math.max(-1, Math.min(1, samples[i] * gain)) * 32767), i * 2);
  }
  return buffer;
}

/**
 * Renders a clip by calling `sample(time, index)` for each sample in turn, then peak-normalizes it to -1 dB as
 * signed 16-bit PCM.
 */
export function render(sampleRate, durationSeconds, sample) {
  const total = Math.floor(sampleRate * durationSeconds);
  const samples = new Float64Array(total);
  let peak = 0;
  for (let i = 0; i < total; i++) {
    samples[i] = sample(i / sampleRate, i);
    peak = Math.max(peak, Math.abs(samples[i]));
  }
  return toPcm16(samples, peak > 0 ? 0.9 / peak : 1);
}
