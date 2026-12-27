import { formatTime, toSlotValue } from "./api.js";

// Checkout's rules for the bag and pickup times, kept apart from the screen
// so they can be tested.

// A cart spanning stalls becomes one order per stall on the backend, each
// with its own pickup slot -- so the slot picker is per stall too.
export function groupByStall(cartItems) {
  const groups = new Map();
  for (const entry of cartItems) {
    if (!groups.has(entry.stallId)) groups.set(entry.stallId, { stallId: entry.stallId, stallName: entry.stallName, entries: [] });
    groups.get(entry.stallId).entries.push(entry);
  }
  return [...groups.values()];
}

// A picked time is only kept while it's still offered and has room.
export function keepBookable(picked, slotsByStall) {
  return Object.fromEntries(Object.entries(picked).filter(([stallId, time]) =>
    slotsByStall[stallId]?.some((slot) => toSlotValue(slot.time) === time && !slot.full)));
}

// Why a pick was dropped, so it doesn't just silently disappear.
export function droppedReason(time, slots) {
  const slot = slots?.find((s) => toSlotValue(s.time) === time);
  return slot?.full
    ? `${formatTime(time)} just filled up. Pick another time.`
    : `${formatTime(time)} has passed. Pick another time.`;
}

// The slot to pre-select from the menu's pickup preference: "ASAP" is the
// first slot with room; a time is that slot if it has room, else the first
// one after it that does.
export function preferredSlot(slots, preferred) {
  const open = slots.filter((slot) => !slot.full);
  const choice = preferred === "ASAP"
    ? open[0]
    : open.find((slot) => toSlotValue(slot.time) === preferred) ?? open.find((slot) => toSlotValue(slot.time) >= preferred);
  return choice ? toSlotValue(choice.time) : null;
}

// A slot's start as an instant, in campus time today.
export function slotInstant(time) {
  const today = new Date().toLocaleDateString("en-CA", { timeZone: "Asia/Kolkata" });
  return new Date(`${today}T${toSlotValue(time)}:00+05:30`);
}

// Drops slots after `latestPickup` (an ISO instant), if there is one.
export function trimSlots(slots, latestPickup) {
  if (!slots || !latestPickup) return slots;
  const cutoff = new Date(latestPickup);
  return slots.filter((slot) => slotInstant(slot.time) <= cutoff);
}
