// CSS motion is cut by the reduced-motion rule in globals.css; anything
// driven from JavaScript (timeouts, vibration) has to ask for itself.
export function reducedMotion() {
  return window.matchMedia("(prefers-reduced-motion: reduce)").matches;
}

// A tiny tap on phones that support it (Android); silent everywhere else.
export function buzz(pattern = 12) {
  if (!reducedMotion()) navigator.vibrate?.(pattern);
}
