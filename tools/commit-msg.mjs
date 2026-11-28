#!/usr/bin/env node
// Checks a commit message as the commit-msg hook (.githooks/commit-msg): a Conventional Commits subject of at most 72
// characters, starting lower case and without a full stop, then a blank line and a body wrapped at 72 (a line with a
// URL may run longer). Messages git writes itself (merges, reverts, fixup!) pass as they are.
//
//   node tools/commit-msg.mjs <message file>
import { readFileSync, realpathSync } from "node:fs";
import { fileURLToPath } from "node:url";

const TYPES = ["feat", "fix", "perf", "refactor", "docs", "test", "build", "ci", "chore", "style", "revert"];
const WIDTH = 72;
const SUBJECT = new RegExp(`^(?:${TYPES.join("|")})(?:\\([a-z0-9][a-z0-9.-]*\\))?!?: (\\S.*)$`);
const GENERATED = /^(?:Merge |Revert "|fixup! |squash! |amend! )/;
const SCISSORS = /^# -+ >8 -+$/;
const LINK = /\bhttps?:\/\/\S/;

/** The message as git stores it: what is above `commit -v`'s scissors line, without comments or stray blank lines. */
function storedLines(text) {
  const lines = [];
  for (const line of text.split("\n")) {
    if (SCISSORS.test(line)) {
      break;
    }
    const trimmed = line.trimEnd();
    if (!trimmed.startsWith("#") && (trimmed !== "" || (lines.length > 0 && lines.at(-1) !== ""))) {
      lines.push(trimmed);
    }
  }
  while (lines.at(-1) === "") {
    lines.pop();
  }
  return lines;
}

const width = (line) => [...line].length;

/** What is wrong with a commit message, each as the rule broken, the line (1 is the subject) and what to do. */
export function problems(text) {
  const lines = storedLines(text);
  if (lines.length === 0 || GENERATED.test(lines[0])) {
    return [];
  }
  const found = [];
  const add = (rule, line, message) => found.push({ rule, line, message });
  const [subject] = lines;
  const match = SUBJECT.exec(subject);
  if (!match) {
    add("subject-format", 1, 'write the subject as "type(scope): description", the scope optional and lower case, '
      + `the type one of ${TYPES.join(", ")}`);
  } else if (/^\p{Lu}/u.test(match[1])) {
    add("subject-case", 1, "start the description in lower case");
  }
  if (subject.endsWith(".")) {
    add("subject-period", 1, "end the subject without a full stop");
  }
  if (width(subject) > WIDTH) {
    add("subject-width", 1, `shorten the subject to ${WIDTH} characters (it has ${width(subject)})`);
  }
  if (lines.length > 1 && lines[1] !== "") {
    add("blank-line", 2, "leave a blank line between the subject and the body");
  }
  lines.forEach((line, index) => {
    if (index > 0 && width(line) > WIDTH && !LINK.test(line)) {
      add("body-width", index + 1, `wrap the body at ${WIDTH} characters (this line has ${width(line)})`);
    }
  });
  return found;
}

if (process.argv[1] && realpathSync(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const found = problems(readFileSync(process.argv[2], "utf8"));
  for (const { line, message } of found) {
    console.error(`commit message, line ${line}: ${message}`);
  }
  if (found.length > 0) {
    console.error("The message is kept in .git/COMMIT_EDITMSG.");
    process.exit(1);
  }
}
