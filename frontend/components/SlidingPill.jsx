"use client";

import { useEffect, useLayoutEffect, useRef } from "react";

const useIsomorphicLayoutEffect = typeof window === "undefined" ? useEffect : useLayoutEffect;

// The white highlight that slides between the buttons of a toggle group. Put
// it first inside the group; it follows whichever button is aria-pressed.
// Until it has measured (and without JavaScript) the pressed button keeps its
// own background; see [data-sliding] in globals.css.
export default function SlidingPill({ className = "bg-white shadow-[0_1px_3px_rgba(0,0,0,.1)]" }) {
  const ref = useRef(null);

  function place() {
    const pill = ref.current;
    const active = pill?.parentElement.querySelector(':scope > [aria-pressed="true"]');
    if (!active || !active.offsetWidth) return;
    pill.style.width = `${active.offsetWidth}px`;
    pill.style.height = `${active.offsetHeight}px`;
    pill.style.transform = `translate(${active.offsetLeft}px, ${active.offsetTop}px)`;
    pill.parentElement.dataset.sliding = "";
  }

  useIsomorphicLayoutEffect(place);

  useEffect(() => {
    const observer = new ResizeObserver(place);
    observer.observe(ref.current.parentElement);
    // Slide only after the first placement, so it doesn't fly in from the corner.
    const frame = requestAnimationFrame(() => ref.current?.classList.add("sliding-pill-moves"));
    return () => {
      observer.disconnect();
      cancelAnimationFrame(frame);
    };
  }, []);

  return <span ref={ref} aria-hidden="true" className={`sliding-pill pointer-events-none absolute top-0 left-0 rounded-full ${className}`} />;
}
