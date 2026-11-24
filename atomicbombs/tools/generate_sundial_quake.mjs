import { encodePcmOgg } from "./ffmpeg.mjs";
import { highPass, lowPass, render, seededRandom, whiteNoise } from "./synth.mjs";

// Run from anywhere: node atomicbombs/tools/generate_sundial_quake.mjs
// Synthesises sundial_quake.ogg, no recordings involved: the ground wave of Sundial's blast arriving under a player's
// feet (32 s). It opens with the hit, a sub-bass thump with the crack of rock splitting, and settles into the body
// of the quake: a deep seismic rumble, a wandering sub tone, bedrock grinding on bedrock, and rock cracking and
// groaning at random through it. The body is kept at a steady level on purpose: SundialQuakeSound shapes it in
// step with the camera's shake, surging and dying away over the half minute, so nothing of that is baked in here.

const sampleRate = 22050;
const random = seededRandom(0x7175616b);
const noise = whiteNoise(random);
const between = (low, high) => low + random() * (high - low);

const duration = 32;
/** The body is held back from the hit, then fades out over the last seconds in case the clip ever runs to its end. */
const bodyFadeIn = 0.25;
const tailFade = 2;

// The rock cracking and groaning through the body: a burst of filtered noise every second or two, some sharp and
// bright, some dull and heavy, and now and then a groan, a low tone bending down as a slab of rock gives way. All
// chosen up front so the clip is the same every time it is generated.
const cracks = [];
const groans = [];
for (let time = 1.2; time < duration - tailFade; time += between(0.5, 2.4)) {
  if (random() < 0.22) {
    groans.push({
      start: time, length: between(0.5, 1.1), from: between(70, 110), to: between(38, 60), gain: between(0.15, 0.35),
    });
  } else {
    cracks.push({ start: time, decay: between(14, 40), bright: random() < 0.5, gain: between(0.2, 0.7) });
  }
}

/** The phase of a tone sweeping linearly from one frequency to another over a length, at a time into it. */
const sweepPhase = (time, length, from, to) => 2 * Math.PI * (from * time + ((to - from) * time * time) / (2 * length));

const bodyLow = lowPass(sampleRate);
const bodyHigh = highPass(sampleRate);
const grindLow = lowPass(sampleRate);
const grindHigh = highPass(sampleRate);
const brightLow = lowPass(sampleRate);
const brightHigh = highPass(sampleRate);
const dullLow = lowPass(sampleRate);
const dullHigh = highPass(sampleRate);
const clapLow = lowPass(sampleRate);
const clapHigh = highPass(sampleRate);
let brown = 0;
let subPhase = 0;

encodePcmOgg("sundial_quake", render(sampleRate, duration, time => {
  // The hit: a thump whose pitch drops from a slap to a sub-bass boom in a tenth of a second, and the rock
  // splitting over it, a clap of bright noise with two more cracks hard behind it.
  const thumpSettle = 0.12;
  const thump = Math.sin(2 * Math.PI * (34 * time + (120 - 34) * thumpSettle * (1 - Math.exp(-time / thumpSettle))))
    * Math.exp(-time * 2.8);
  const clapNoise = clapHigh(clapLow(noise(), 1800), 220);
  const crackAt = (at, gain, decay) => (time > at ? gain * Math.exp(-(time - at) * decay) : 0);
  const clap = clapNoise * (Math.exp(-time * 16) + crackAt(0.38, 0.6, 24) + crackAt(0.95, 0.4, 30));

  // The body: brown noise kept under 110 Hz for the ground itself, a sub tone wandering under it, and a band of
  // noise grinding between 120 and 400 Hz that swells and fades on its own slow cycles.
  brown = Math.max(-1, Math.min(1, brown + noise() * 0.08));
  const ground = bodyHigh(bodyLow(brown, 110), 18) * 3.2;
  const wobble = 36 + 7 * Math.sin(time * 0.6) + 3 * Math.sin(time * 2.9);
  subPhase += (2 * Math.PI * wobble) / sampleRate;
  const sub = Math.sin(subPhase) * 0.3;
  const grindSwell = 0.45 + 0.55 * Math.sin(time * 1.7) * Math.sin(time * 0.43);
  const grind = grindHigh(grindLow(noise(), 240 + 160 * grindSwell), 120) * grindSwell * 1.1;

  // The cracks and groans, each shaped out of one shared bright and one dull noise stream.
  const bright = brightHigh(brightLow(noise(), 1600), 350);
  const dull = dullHigh(dullLow(noise(), 520), 120);
  let crackle = 0;
  for (const crack of cracks) {
    const since = time - crack.start;
    if (since >= 0 && since < 0.6) {
      crackle += (crack.bright ? bright : dull) * crack.gain * Math.exp(-since * crack.decay);
    }
  }
  for (const groan of groans) {
    const since = time - groan.start;
    if (since >= 0 && since < groan.length) {
      const envelope = Math.sin((Math.PI * since) / groan.length);
      crackle += Math.sin(sweepPhase(since, groan.length, groan.from, groan.to)) * groan.gain * envelope;
    }
  }

  // The hit is the loudest thing in the clip by some way: the body sits well under it, and the game turns it up
  // and down from there.
  const bodyLevel = 0.5 * Math.min(1, time / bodyFadeIn) * Math.min(1, (duration - time) / tailFade);
  return thump * 1.4 + clap * 1.1 + (ground * 0.5 + sub + grind * 0.35 + crackle * 0.5) * bodyLevel;
}), sampleRate);
