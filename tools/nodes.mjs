// The Stonecutter tree as the tools see it: its nodes, each named <minecraft>-<loader> by its folder in
// atomicbombs/versions, with its versions in the gradle.properties there, beside the tree's own (the mod's id, name,
// jar name and version) in atomicbombs/gradle.properties. Shared by the tools so each reads them the one way.
//
//   node tools/nodes.mjs --released-jars    the jars a release takes, one per line, failing if one is not built
import { existsSync, readdirSync, readFileSync, realpathSync } from "node:fs";
import { dirname, join, relative } from "node:path";
import { fileURLToPath } from "node:url";

/** The repository's root, and the tree's folder in it. */
export const ROOT = join(dirname(fileURLToPath(import.meta.url)), "..");
export const TREE = join(ROOT, "atomicbombs");

/** Every node, by name, in order: each folder in atomicbombs/versions with its gradle.properties, not a leftover. */
export function nodes() {
  return readdirSync(join(TREE, "versions")).filter((node) => existsSync(join(nodeDir(node), "gradle.properties")))
    .sort();
}

/** A node's folder, where its build and runs are. */
export function nodeDir(node) {
  return join(TREE, "versions", node);
}

/** A node's loader: the part of its name after the last dash. */
export function loaderOf(node) {
  return node.slice(node.lastIndexOf("-") + 1);
}

/** A node's gradle.properties, as a map. */
export function nodeProperties(node) {
  return readProperties(join(nodeDir(node), "gradle.properties"));
}

/** The tree's gradle.properties, as a map: the mod's id, name, jar name and version. */
export function treeProperties() {
  return readProperties(join(TREE, "gradle.properties"));
}

/** The jar a node's build leaves in build/libs, for the mod's version now, named for its Minecraft version (26.1.2). */
export function jarOf(node) {
  const tree = treeProperties();
  const minecraft = nodeProperties(node).minecraft_version;
  return join(ROOT, "build", "libs", `${tree.archives_name}-${tree.mod_version}+${minecraft}-${loaderOf(node)}.jar`);
}

/** Whether a Minecraft version is a release (26.4) rather than a snapshot, pre-release or candidate (26.4-pre-3). */
export function isReleaseVersion(minecraft) {
  return !minecraft.includes("-");
}

/** Whether a node's jar goes out with a release: only once the Minecraft version it is built against is released. */
function isReleased(node) {
  return isReleaseVersion(nodeProperties(node).minecraft_version);
}

/** A gradle.properties file as a map, comments left out. */
function readProperties(file) {
  const lines = readFileSync(file, "utf8").split("\n").filter((line) => line.includes("=") && !line.startsWith("#"));
  const pairs = lines.map((line) => [line.slice(0, line.indexOf("=")), line.slice(line.indexOf("=") + 1)]);
  return Object.fromEntries(pairs.map(([key, value]) => [key.trim(), value.trim()]));
}

if (process.argv[1] && realpathSync(process.argv[1]) === fileURLToPath(import.meta.url)) {
  if (process.argv[2] !== "--released-jars") {
    console.error("usage: node tools/nodes.mjs --released-jars");
    process.exit(2);
  }
  const jars = nodes().filter(isReleased).map(jarOf);
  const missing = jars.filter((jar) => !existsSync(jar));
  for (const jar of missing) {
    console.error(`not built: ${relative(ROOT, jar)}`);
  }
  if (missing.length > 0) {
    process.exit(1);
  }
  console.log(jars.map((jar) => relative(ROOT, jar)).join("\n"));
}
