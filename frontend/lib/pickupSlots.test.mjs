import assert from "node:assert/strict";
import { test } from "node:test";
import { droppedReason, groupByStall, keepBookable, preferredSlot, slotInstant, trimSlots } from "./pickupSlots.js";

const slots = [{ time: "12:00:00", full: true }, { time: "12:15:00", full: false }, { time: "12:30:00", full: true }, { time: "12:45:00", full: false }];

test("the bag splits into one order per stall, in the order added", () => {
  const entries = [{ stallId: 2, stallName: "B", n: 1 }, { stallId: 1, stallName: "A", n: 2 }, { stallId: 2, stallName: "B", n: 3 }];
  assert.deepEqual(groupByStall(entries).map((g) => [g.stallName, g.entries.map((e) => e.n)]), [["B", [1, 3]], ["A", [2]]]);
});

test("a picked time is dropped once it's full, gone or its stall is", () => {
  assert.deepEqual(keepBookable({ 1: "12:15" }, { 1: slots }), { 1: "12:15" });
  assert.deepEqual(keepBookable({ 1: "12:00" }, { 1: slots }), {});
  assert.deepEqual(keepBookable({ 1: "11:45" }, { 1: slots }), {});
  assert.deepEqual(keepBookable({ 1: "12:15" }, { 1: null }), {});
});

test("says why a time was dropped", () => {
  assert.match(droppedReason("12:00", slots), /^12:00 PM just filled up/);
  assert.match(droppedReason("11:45", slots), /^11:45 AM has passed/);
});

test("pre-selects the preferred time, or the next one with room", () => {
  assert.equal(preferredSlot(slots, "ASAP"), "12:15");
  assert.equal(preferredSlot(slots, "12:45"), "12:45");
  assert.equal(preferredSlot(slots, "12:30"), "12:45");
  assert.equal(preferredSlot(slots, "13:00"), null);
  assert.equal(preferredSlot([], "ASAP"), null);
});

test("hides slots after the latest pickup", () => {
  assert.deepEqual(trimSlots(slots, slotInstant("12:15:00").toISOString()).map((s) => s.time), ["12:00:00", "12:15:00"]);
  assert.equal(trimSlots(slots, null), slots);
  assert.equal(trimSlots(null, "2026-01-01T00:00:00Z"), null);
});
