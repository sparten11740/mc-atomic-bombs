// Which Minecraft versions count as released, for tools/nodes.mjs's release rule.
//
//   node --test tools/*.test.mjs
import assert from "node:assert/strict";
import { test } from "node:test";
import { isReleaseVersion } from "./nodes.mjs";

test("releases count, whatever their numbering", () => {
  for (const version of ["1.21.1", "1.21.11", "26.1.2", "26.4"]) {
    assert.equal(isReleaseVersion(version), true, version);
  }
});

test("snapshots, pre-releases and release candidates do not", () => {
  for (const version of ["26.4-snapshot-10", "26.4-pre-3", "26.4-rc-1", "1.21-pre1"]) {
    assert.equal(isReleaseVersion(version), false, version);
  }
});
