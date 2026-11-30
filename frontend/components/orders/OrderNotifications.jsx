"use client";

import { useEffect, useRef, useState } from "react";

// Notifications are local to the student's device. They deliberately carry
// no order contents, so a lock-screen alert cannot expose a meal or price.
export default function OrderNotifications({ order }) {
  const [permission, setPermission] = useState(() => (typeof Notification === "undefined" ? null : Notification.permission));
  const previousStatus = useRef(order.status);

  useEffect(() => {
    const previous = previousStatus.current;
    previousStatus.current = order.status;
    if (previous === order.status || order.status !== "READY" || permission !== "granted") return;
    new Notification("Your MealDeck order is ready", {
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
