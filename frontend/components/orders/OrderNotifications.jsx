"use client";

import { useEffect, useRef, useState } from "react";
import { buzz } from "../../lib/motion";

// Notifications are local to the student's device. They deliberately carry
// no order contents, so a lock-screen alert cannot expose a meal or price.
// Android Chrome only allows notifications from a service worker; desktop
// browsers without one registered (next dev) take the plain constructor.
async function notify(title, options) {
  try {
    const registration = await navigator.serviceWorker?.getRegistration();
    if (registration) await registration.showNotification(title, options);
    else new Notification(title, options);
  } catch {
    // The status on screen still says it's ready.
  }
}

export default function OrderNotifications({ order }) {
  const [permission, setPermission] = useState(() => (typeof Notification === "undefined" ? null : Notification.permission));
  const previousStatus = useRef(order.status);

  useEffect(() => {
    const previous = previousStatus.current;
    previousStatus.current = order.status;
    if (previous === order.status || order.status !== "READY") return;
    buzz([60, 60, 60]);
    if (permission !== "granted") return;
    notify("Your MealDeck order is ready", {
      body: `${order.stallName} · Order #${order.id}`,
      tag: `mealdeck-order-${order.code}`,
    });
  }, [order, permission]);

  if (permission !== "default") return null;
  return (
    <button
      type="button"
      onClick={() => Notification.requestPermission().then(setPermission, () => {})}
      className="mt-4 text-sm font-semibold text-mint-ink underline underline-offset-2 hover:text-ink"
    >
      Notify me when it&apos;s ready
    </button>
  );
}
