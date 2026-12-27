import assert from "node:assert/strict";
import { test } from "node:test";
import { bagCount, choiceText, dishFor, formatChoices, groupDishes, lineKey, needsSheet, parseChoices } from "./menuDishes.js";

const item = (id, name, price, extra = {}) => ({ id, name, price, category: "Mains", ...extra });
const bread = { choices: [{ name: "Bread", options: ["Naan", "Roti"] }] };

test("sizes of one dish become one entry, cheapest first", () => {
  const [korma, dal] = groupDishes([item(1, "Korma (400gm)", 300), item(2, "Dal", 120), item(3, "Korma (250gm)", 200)]);
  assert.equal(korma.base, "Korma");
  assert.deepEqual(korma.variants.map((v) => v.label), ["250gm", "400gm"]);
  assert.equal(needsSheet(korma), true);
  assert.equal(dal.base, "Dal");
  assert.equal(needsSheet(dal), false);
});

test("a lone size keeps its full name, and categories don't mix", () => {
  assert.equal(groupDishes([item(1, "Korma (400gm)", 300)])[0].base, "Korma (400gm)");
  assert.equal(groupDishes([item(1, "Roll (Egg)", 60), item(2, "Roll (Veg)", 50, { category: "Snacks" })]).length, 2);
});

test("the same dish with other choices is its own bag line", () => {
  const thali = item(7, "Thali", 150, bread);
  assert.equal(choiceText(thali, { Bread: "Roti" }), "Bread: Roti");
  assert.notEqual(lineKey(7, { Bread: "Roti" }, thali), lineKey(7, { Bread: "Naan" }, thali));
  assert.equal(lineKey(2, undefined, item(2, "Dal", 120)), "2");
});

test("counts a dish across its lines in the bag", () => {
  const thali = item(7, "Thali", 150, bread);
  const cart = { a: { item: thali, quantity: 2 }, b: { item: thali, quantity: 1 }, c: { item: item(2, "Dal", 120), quantity: 5 } };
  assert.equal(bagCount(cart, dishFor(thali)), 3);
});

test("choices survive being edited as text", () => {
  const groups = [{ name: "Bread", options: ["Naan ×1", "Roti ×2"] }, { name: "Style", options: ["Dry", "Gravy"] }];
  assert.deepEqual(parseChoices(formatChoices(groups)), groups);
  assert.deepEqual(parseChoices(""), []);
});
