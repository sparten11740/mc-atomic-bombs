import { fileURLToPath } from "node:url";
import { resolve } from "node:path";

// Where the asset scripts read and write, resolved from this file so they run from any folder.

/** The mod's folder, the one holding src/ and tools/. */
export const MOD_ROOT = fileURLToPath(new URL("..", import.meta.url));
/** The asset scripts themselves, the Blockbench sources and the source recordings. */
export const TOOLS_DIR = resolve(MOD_ROOT, "tools");
/** The mod's own resource pack namespace. */
export const ASSETS_DIR = resolve(MOD_ROOT, "src/main/resources/assets/atomicbombs");
/** Every texture of the mod's namespace; block textures sit in its block/ folder. */
export const TEXTURES_DIR = resolve(ASSETS_DIR, "textures");
/** The block textures, which the Blockbench models are painted with. */
export const BLOCK_TEXTURES_DIR = resolve(TEXTURES_DIR, "block");
/** The game's own textures, for the few the mod overrides. */
export const VANILLA_TEXTURES_DIR = resolve(MOD_ROOT, "src/main/resources/assets/minecraft/textures");
/** The exported block models. */
export const BLOCK_MODELS_DIR = resolve(ASSETS_DIR, "models/block");
/** The exported blockstates. */
export const BLOCKSTATES_DIR = resolve(ASSETS_DIR, "blockstates");
/** The generated .ogg sounds. */
export const SOUNDS_DIR = resolve(ASSETS_DIR, "sounds");

/** The CC0 explosion both blasts are cut from (credited in AUDIO_CREDITS.md). */
export const EXPLOSION_RECORDING = resolve(TOOLS_DIR, "audio/red-library-R09-52-huge-explosion-with-long-decay.flac");
/** The explosion's own sample rate: playing it back at a fraction of this slows it down and lowers its pitch. */
export const EXPLOSION_RECORDING_RATE = 48000;
/** The public-domain civil defense siren the fuse sounds (credited in AUDIO_CREDITS.md). */
export const SIREN_RECORDING = resolve(TOOLS_DIR, "audio/civil-defense-siren-waver.ogg");
