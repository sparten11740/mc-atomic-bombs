import { encodePcmOgg } from "./ffmpeg.mjs";
import { highPass, lowPass, render, seededRandom, whiteNoise } from "./synth.mjs";

// Run from anywhere: node atomicbombs/tools/generate_nuke_ambience.mjs
// Synthesizes four clips, no recordings involved:
//   nuke_wind.ogg     the blast wind roaring past a player as the dust wall reaches them (3.5 s)
//   nuke_rumble.ogg   the long low rumble that arrives seconds after the flash for distant observers (9 s)
//   nuke_tinnitus.ogg the ringing in the ears after a close blast (7 s)
//   winter_wind.ogg   the endless wind of Sundial's nuclear winter, a seamless loop (16 s)

const sampleRate = 22050;
// One random stream through all four clips, in this order, so each comes out the same every time.
const random = seededRandom(0x6e756b65);
const noise = whiteNoise(random);

// Wind: band-limited noise whose brightness rises as the front arrives and falls as it passes, with a slow
// flutter so it does not sound like a steady hiss. It swells to its loudest as the front reaches the player and dies
// away to nothing at the clip's very end.
{
  const duration = 3.5;
  const attack = 1.52;
  const low = lowPass(sampleRate);
  const high = highPass(sampleRate);
  encodePcmOgg("nuke_wind", render(sampleRate, duration, time => {
    const t = time / duration;
    const swell = time < attack
      ? Math.sin((Math.PI / 2) * (time / attack))
      : Math.cos((Math.PI / 2) * ((time - attack) / (duration - attack)));
    const envelope = Math.pow(swell, 0.7);
    const flutter = 1 + 0.25 * Math.sin(time * 9.1) * Math.sin(time * 2.3);
    const cutoff = 250 + 1400 * Math.sin(Math.PI * t) * flutter;
    return high(low(noise(), cutoff), 90) * envelope * 2.5;
  }), sampleRate);
}

// Rumble: brown noise (integrated white) kept below ~90 Hz, a wandering sub-bass tone underneath, and a swell
// that takes a second and a half to arrive and the rest of the clip to fade, with the odd distant crack.
{
  const duration = 9;
  let brown = 0;
  const low = lowPass(sampleRate);
  const high = highPass(sampleRate);
  let phase = 0;
  encodePcmOgg("nuke_rumble", render(sampleRate, duration, time => {
    const t = time / duration;
    brown = Math.max(-1, Math.min(1, brown + noise() * 0.08));
    const envelope = Math.min(1, time / 1.5) * Math.pow(1 - t, 1.6);
    const wobble = 32 + 14 * Math.sin(time * 0.8) + 6 * Math.sin(time * 3.7);
    phase += (2 * Math.PI * wobble) / sampleRate;
    const sub = Math.sin(phase) * 0.45;
    const body = high(low(brown, 90), 20) * 3.0;
    const crackle = random() < 0.0008 ? noise() * 0.6 : 0;
    return (body + sub + crackle) * envelope;
  }), sampleRate);
}

// Tinnitus: a thin high ring that is loud at once and dies away exponentially, with a faint beating partner.
{
  const duration = 7;
  encodePcmOgg("nuke_tinnitus", render(sampleRate, duration, time => {
    const envelope = Math.exp(-time * 0.55) * Math.min(1, time / 0.02);
    const tone = Math.sin(2 * Math.PI * 3900 * time) * 0.8 + Math.sin(2 * Math.PI * 3906 * time) * 0.25;
    return tone * envelope;
  }), sampleRate);
}

// Winter wind: the endless gale of Sundial's nuclear winter, a 16 s loop. Low, howling noise whose gusts swell and
// fade on cycles that divide the loop's length, and a whistle drifting in pitch above it. The loop's last two seconds
// are rendered on and cross-faded into its first two, so it repeats without a seam.
{
  const duration = 16;
  const overlap = 2;
  const low = lowPass(sampleRate);
  const high = highPass(sampleRate);
  const whistleBand = lowPass(sampleRate);
  const whistleHigh = highPass(sampleRate);
  const cycle = k => time => Math.sin((2 * Math.PI * k * time) / duration);
  const [slow, gust, flutter] = [cycle(1), cycle(3), cycle(7)];
  const total = Math.floor(sampleRate * (duration + overlap));
  const raw = new Float64Array(total);
  for (let i = 0; i < total; i++) {
    const time = i / sampleRate;
    const strength = 0.55 + 0.25 * slow(time) + 0.2 * gust(time) * (0.6 + 0.4 * flutter(time));
    const roar = high(low(noise(), 180 + 420 * strength), 40) * strength;
    const whistleCutoff = 700 + 500 * (0.5 + 0.5 * gust(time + 1.3));
    const whistle = whistleHigh(whistleBand(noise(), whistleCutoff), whistleCutoff * 0.8) * Math.max(0, strength - 0.55) * 1.5;
    raw[i] = roar * 2.2 + whistle;
  }
  const looped = Math.floor(sampleRate * duration);
  const fade = Math.floor(sampleRate * overlap);
  encodePcmOgg("winter_wind", render(sampleRate, duration, (time, i) => {
    if (i >= fade) {
      return raw[i];
    }
    const t = i / fade;
    return raw[i] * Math.sqrt(t) + raw[looped + i] * Math.sqrt(1 - t);
  }), sampleRate);
}
