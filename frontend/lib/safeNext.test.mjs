import assert from "node:assert/strict";
import { test } from "node:test";
import { safeNext } from "./safeNext.js";

test("keeps paths on this site", () => {
  for (const path of ["/", "/mess", "/?stall=3", "/orders?a=1&b=2#top"]) assert.equal(safeNext(path), path);
});

test("anything that could leave the site goes home instead", () => {
  const elsewhere = [
    "//evil.example", "/\\evil.example", "/\t/evil.example", "/\n/evil.example", "\\\\evil.example",
    "/.//evil.example", "/x/..//evil.example", "https://evil.example", "javascript:alert(1)", "evil.example", "", undefined, ["/a", "/b"],
  ];
  for (const value of elsewhere) assert.equal(safeNext(value), "/", JSON.stringify(value));
});
