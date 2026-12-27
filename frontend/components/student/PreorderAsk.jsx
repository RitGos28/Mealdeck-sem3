"use client";

import { useCallback, useEffect, useState } from "react";
import Toast from "../Toast";
import { api } from "../../lib/api";

// "Want to pre-order here?" on a stall that's menu only: one tap tells us
// you'd use pre-ordering at this stall (tap again to take it back). We count
// the taps per stall to show the stall how many students asked. Logged-out
// visitors get a toast with a way to log in, and stay on the menu.
// `user` is from useCurrentUser: undefined while loading, null when logged
// out. Vendors and admins can't ask, so they don't see the button.
export default function PreorderAsk({ stall, user, className = "" }) {
  const isStudent = user?.role === "STUDENT";
  // loading | none | asked | error, for a logged-in student
  const [state, setState] = useState("loading");
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [justAsked, setJustAsked] = useState(false);
  const [loginToast, setLoginToast] = useState(0); // see Toast's `shown`
  const closeToast = useCallback(() => setLoginToast(0), []);

  useEffect(() => {
    if (!isStudent) return undefined;
    let active = true;
    api("/api/preorder-requests").then(
      (ids) => active && setState(ids.includes(stall.id) ? "asked" : "none"),
      () => active && setState("error"),
    );
    return () => { active = false; };
  }, [stall.id, isStudent]);

  if (user === undefined || (user && !isStudent)) return null;
  if (isStudent && (state === "loading" || state === "error")) return null;

  const askToLogIn = () => setLoginToast((count) => count + 1);

  async function toggle() {
    if (!isStudent) {
      askToLogIn();
      return;
    }
    setBusy(true);
    setMessage("");
    try {
      await api(`/api/preorder-requests/${stall.id}`, { method: state === "asked" ? "DELETE" : "PUT" });
      setState(state === "asked" ? "none" : "asked");
      setJustAsked(state !== "asked");
    } catch (err) {
      // The login ran out while the page was open.
      if (err.status === 401 || err.status === 403) askToLogIn();
      else setMessage(err.message);
    } finally {
      setBusy(false);
    }
  }

  const asked = isStudent && state === "asked";
  return (
    <div className={className}>
      <button
        type="button"
        onClick={toggle}
        disabled={busy}
        aria-pressed={asked}
        className={`press flex min-h-11 items-center rounded-full px-4 text-sm font-semibold disabled:opacity-60 ${justAsked ? "pop " : ""}${asked ? "bg-mint text-mint-ink hover:bg-[#D8E8DC]" : "border border-deck text-deck hover:bg-mint"}`}
      >
        {asked ? "✓ You asked for pre-orders here · undo" : "Want to pre-order here?"}
      </button>
      <p className="mt-1.5 text-xs text-muted">We count these and show the stall how many students asked.</p>
      {message && <p role="alert" className="mt-1 text-xs text-danger">{message}</p>}
      <Toast
        shown={loginToast}
        message="Please log in to use this feature."
        actionLabel="Log in"
        actionHref={`/login?next=${encodeURIComponent(`/?stall=${stall.id}`)}`}
        onClose={closeToast}
      />
    </div>
  );
}
