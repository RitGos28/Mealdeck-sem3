"use client";

import { useCallback, useState } from "react";
import Toast from "./Toast";

// For a tap that needs a student login. Call askToLogIn() and render
// loginToast somewhere in the component (inside the sheet, if it's in one).
// "Log in" comes back to the page it was tapped on. The message names the
// account type because vendors and admins, who are logged in, can see it too.
export function useLoginToast() {
  const [toast, setToast] = useState({ shown: 0, next: "/" });
  const close = useCallback(() => setToast((current) => ({ ...current, shown: 0 })), []);
  const askToLogIn = useCallback(() => {
    const next = window.location.pathname + window.location.search;
    setToast((current) => ({ shown: current.shown + 1, next }));
  }, []);
  const loginToast = (
    <Toast
      shown={toast.shown}
      message="Please log in with a student account to use this feature."
      actionLabel="Log in"
      actionHref={`/login?next=${encodeURIComponent(toast.next)}`}
      onClose={close}
    />
  );
  return [askToLogIn, loginToast];
}
