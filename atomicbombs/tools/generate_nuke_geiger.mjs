import { encodePcmOgg } from "./ffmpeg.mjs";
import { seededRandom, toPcm16, whiteNoise } from "./synth.mjs";

// A few seconds of Geiger counter clicks: random (Poisson-spaced) sharp impulses with a short metallic ring.
// The server re-plays this clip to players inside the fallout zone; because the click pattern is random, the
// clip boundaries are inaudible even though the file is not a seamless loop.
const sampleRate = 22050;
const durationSeconds = 3;
const totalSamples = sampleRate * durationSeconds;
const clicksPerSecond = 11;
const mixed = new Float64Array(totalSamples);

// Deterministic generator so the asset is reproducible.
const random = seededRandom(0x6e756b65);
const noise = whiteNoise(random);

function addClick(startSample, amplitude) {
  const ring = 2800 + random() * 1200;
  const length = Math.floor(sampleRate * 0.006);
  for (let i = 0; i < length && startSample + i < totalSamples; i++) {
    const t = i / sampleRate;
    const envelope = Math.exp(-t / 0.0009);
    const crackle = noise() * 0.55;
    const tone = Math.sin(2 * Math.PI * ring * t) * 0.75;
    mixed[startSample + i] += amplitude * envelope * (crackle + tone);
  }
}

let time = 0.02;
while (time < durationSeconds - 0.01) {
  addClick(Math.floor(time * sampleRate), 0.45 + random() * 0.55);
  // Occasional tight bursts, as a real counter clusters its counts.
  if (random() < 0.18) {
    time += 0.012 + random() * 0.02;
  } else {
    time += -Math.log(1 - random()) / clicksPerSecond;
  }
}

// A whisper of static so the gaps between clicks are not digital silence.
for (let i = 0; i < totalSamples; i++) {
  mixed[i] += noise() * 0.004;
}

encodePcmOgg("nuke_geiger", toPcm16(mixed), sampleRate);
