"use client";

import Link from "next/link";
import { useEffect, useState } from "react";

const SHOW_MS = 8000;

// A short message above the bottom tabs, with one link to act on it.
// `shown` is 0 while closed; count it up to show the toast (or to restart its
// timer). It closes itself after a few seconds, but not while it's hovered,
// focused or touched. Rendered in place rather than in a portal, so inside a
// BagSheet it stays within the sheet's focus trap. Only one shows at a time:
// a new one closes any other. `onClose` must be stable (useCallback).
export default function Toast({ shown, message, actionLabel, actionHref, onClose }) {
  const [held, setHeld] = useState(false);

  useEffect(() => {
    if (!shown || held) return undefined;
    const timer = setTimeout(onClose, SHOW_MS);
    return () => clearTimeout(timer);
  }, [shown, held, onClose]);

  useEffect(() => {
    if (!shown) return undefined;
    window.dispatchEvent(new Event("mealdeck:toast"));
    window.addEventListener("mealdeck:toast", onClose);
    return () => window.removeEventListener("mealdeck:toast", onClose);
  }, [shown, onClose]);

  function dismiss() {
    setHeld(false);
    onClose();
  }

  // The status region is always there, so screen readers notice it filling.
  return (
    <div role="status" className="pointer-events-none fixed inset-x-4 bottom-[calc(5rem+env(safe-area-inset-bottom))] z-50 flex justify-center lg:bottom-6">
      {shown > 0 && (
        <div
          onMouseEnter={() => setHeld(true)}
          onMouseLeave={() => setHeld(false)}
          onFocus={() => setHeld(true)}
          onBlur={() => setHeld(false)}
          onTouchStart={() => setHeld(true)}
          className="toast pointer-events-auto flex w-full max-w-md items-center gap-1 rounded-2xl bg-ink py-1.5 pr-1.5 pl-4 text-left text-sm text-white shadow-[0_18px_36px_-12px_rgba(11,31,20,.6)]"
        >
          <span className="min-w-0 flex-1 py-1.5">{message}</span>
          <Link href={actionHref} className="flex h-11 shrink-0 items-center rounded-full bg-white px-4 font-semibold text-deck hover:bg-mint focus-visible:outline-white">{actionLabel}</Link>
          <button type="button" onClick={dismiss} aria-label="Dismiss" className="flex size-11 shrink-0 items-center justify-center rounded-full text-xl text-on-deck hover:bg-white/10 hover:text-white focus-visible:outline-white">×</button>
        </div>
      )}
    </div>
  );
}
