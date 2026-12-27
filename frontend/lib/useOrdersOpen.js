"use client";

import { useEffect, useState } from "react";

// Whether any stall takes pre-orders yet. While every stall is "menu only",
// pages hide what only makes sense with ordering (pickup time, My orders).
// One fetch per page load, shared by every component that asks.
let pending = null;

function loadOrdersOpen() {
  if (!pending) {
    pending = fetch("/api/stalls")
      .then((res) => (res.ok ? res.json() : null))
      // If the stall list can't be read, keep the ordering links rather than guess.
      .then((stalls) => (Array.isArray(stalls) ? stalls.some((stall) => !stall.listingOnly) : true))
      .catch(() => true);
  }
  return pending;
}

// null while loading, then true or false. `known` skips the fetch when the
// caller already has the stall list.
export function useOrdersOpen(known) {
  const [open, setOpen] = useState(known ?? null);

  useEffect(() => {
    if (known !== undefined) return;
    let live = true;
    loadOrdersOpen().then((value) => { if (live) setOpen(value); });
    return () => { live = false; };
  }, [known]);

  return known ?? open;
}
