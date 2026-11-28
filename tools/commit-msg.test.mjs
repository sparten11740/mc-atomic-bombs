// Every rule of tools/commit-msg.mjs on a message that keeps it and on one that breaks it.
//
//   node --test tools/*.test.mjs
import assert from "node:assert/strict";
import { test } from "node:test";
import { problems } from "./commit-msg.mjs";

const broken = (text) => problems(text).map(({ rule, line }) => `${rule}:${line}`);
const subjectOf = (length) => "fix: " + "a".repeat(length - 5);
const bodyLineOf = (length) => "b".repeat(length);

test("a subject with a body, trailers and a long URL line passes", () => {
  const message = [
    "fix(crater): cut chunks that load just as the crater passes them",
    "",
    "A chunk that finished loading just as the crater reached it was skipped",
    "and left standing; the crater now looks those over once a second.",
    "See https://example.com/a/rather/long/path/that/runs/well/past/the/wrap/width",
    "",
    "Co-Authored-By: Someone <someone@example.com>",
    "",
  ].join("\n");
  assert.deepEqual(broken(message), []);
});

test("a bare subject, a breaking change and a scope with digits and dots pass", () => {
  assert.deepEqual(broken("feat!: rename the mods to Atomic Bombs"), []);
  assert.deepEqual(broken("build(26.3): bump neoforge to 26.3.1-beta"), []);
  assert.deepEqual(broken("chore(nuclear-winter): 3 more bars"), []);
});

test("messages git writes itself pass", () => {
  assert.deepEqual(broken("Merge branch 'sundial' into master"), []);
  assert.deepEqual(broken('Revert "feat(sundial): add a hatch"\n\nThis reverts commit 0123456.'), []);
  assert.deepEqual(broken("fixup! fix(crater): cut chunks"), []);
  assert.deepEqual(broken("squash! fix(crater): cut chunks"), []);
  assert.deepEqual(broken("amend! fix(crater): cut chunks"), []);
});

test("an empty message is left to git", () => {
  assert.deepEqual(broken("\n# Please enter the commit message for your changes.\n"), []);
});

test("a subject without a known type or with a capitalised scope is refused", () => {
  assert.deepEqual(broken("Cut chunks that load as the crater passes"), ["subject-format:1"]);
  assert.deepEqual(broken("feature: cut chunks"), ["subject-format:1"]);
  assert.deepEqual(broken("fix(Crater): cut chunks"), ["subject-format:1"]);
  assert.deepEqual(broken("fix:cut chunks"), ["subject-format:1"]);
  assert.deepEqual(broken("fix: "), ["subject-format:1"]);
});

test("a description starting in upper case is refused", () => {
  assert.deepEqual(broken("fix(crater): Cut chunks"), ["subject-case:1"]);
  assert.deepEqual(broken("fix(crater): Écrase the chunks"), ["subject-case:1"]);
});

test("a subject ending in a full stop is refused", () => {
  assert.deepEqual(broken("fix(crater): cut chunks."), ["subject-period:1"]);
});

test("a subject is at most 72 characters", () => {
  assert.deepEqual(broken(subjectOf(72)), []);
  assert.deepEqual(broken(subjectOf(73)), ["subject-width:1"]);
});

test("the body starts after a blank line", () => {
  assert.deepEqual(broken("fix: cut chunks\nA chunk was skipped."), ["blank-line:2"]);
});

test("body lines are at most 72 characters, counted as characters, not bytes", () => {
  assert.deepEqual(broken(`fix: cut chunks\n\n${bodyLineOf(72)}\n${"×".repeat(72)}`), []);
  assert.deepEqual(broken(`fix: cut chunks\n\nfine\n${bodyLineOf(73)}`), ["body-width:4"]);
});

test("comments, the scissors line and the diff under it are not part of the message", () => {
  const message = [
    "# A comment before the subject",
    "fix: cut chunks",
    "",
    "# A comment inside the body",
    bodyLineOf(73),
    "# ------------------------ >8 ------------------------",
    "# Do not modify or remove the line above.",
    "diff --git a/x b/x",
    `+${bodyLineOf(120)}`,
  ].join("\n");
  assert.deepEqual(broken(message), ["body-width:3"]);
});

test("each broken rule is reported with what to do", () => {
  const found = problems(`Fixed it.\n${bodyLineOf(80)}`);
  assert.deepEqual(found.map(({ rule }) => rule), ["subject-format", "subject-period", "blank-line", "body-width"]);
  for (const { message } of found) {
    assert.match(message, /^[a-z]/);
  }
});
