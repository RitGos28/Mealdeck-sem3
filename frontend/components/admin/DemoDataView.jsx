"use client";

import { useEffect, useState } from "react";
import { api, formatTime } from "../../lib/api";

// The public demo logins (shared with Play reviewers) and their orders at
// real stalls, which no stall ever sees. Cleared nightly; or clear now.
export default function DemoDataView() {
  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  async function load() {
    try {
      setData(await api("/api/admin/demo"));
      setError(null);
    } catch (err) {
      setError(err.message);
    }
  }

  useEffect(() => {
    const timer = setTimeout(load, 0);
    return () => clearTimeout(timer);
  }, []);

  async function clearAll() {
    if (!window.confirm("Delete every demo order now?")) return;
    setBusy(true);
    try {
      await api("/api/admin/demo/orders", { method: "DELETE" });
      await load();
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  }

  if (error) return <p className="rounded-xl bg-[#fbe9e7] px-4 py-3 text-sm text-[#9a4a3f]" role="alert">{error}</p>;
  if (!data) return <p className="py-10 text-center text-gray-500" role="status">Loading…</p>;

  return (
    <section className="space-y-5">
      <div>
        <h2 className="font-display text-2xl font-bold">Demo data</h2>
        <p className="mt-1 max-w-2xl text-sm text-gray-500">
          The demo student login is public (for Play reviewers). Its orders at real stalls are kept here instead: no stall sees them, they don&apos;t count in the Overview, and they&apos;re cleared every night. At the MealDeck Demo stall its orders are ordinary, so the demo vendor can try the whole flow.
        </p>
      </div>
      <div className="rounded-2xl border border-[#e1e8dd] bg-white p-4 text-sm">
        <p className="font-semibold text-gray-700">Demo logins</p>
        <ul className="mt-1 text-gray-600">
          {data.accounts.map((email) => <li key={email}>{email} · student</li>)}
          <li>vendor@mealdeck.in · vendor of the MealDeck Demo stall</li>
        </ul>
      </div>
      <div className="flex items-center justify-between">
        <p className="text-sm font-semibold text-gray-700">{data.orders.length} demo order{data.orders.length === 1 ? "" : "s"}</p>
        <button type="button" onClick={clearAll} disabled={busy || data.orders.length === 0} className="rounded-xl border border-[#e3c5c0] px-3 py-2 text-sm font-semibold text-[#a34c43] hover:bg-[#fbe9e7] disabled:opacity-50">
          {busy ? "Clearing…" : "Clear demo orders now"}
        </button>
      </div>
      {data.orders.length > 0 && (
        <ul className="space-y-2">
          {data.orders.map((order) => (
            <li key={order.code} className="rounded-xl border border-[#e1e8dd] bg-white p-3 text-sm">
              <p className="font-semibold">{order.stallName} · pick up {formatTime(order.pickupTime)} · {order.pickupDate}</p>
              <p className="text-gray-600">{order.items.map((item) => `${item.quantity}× ${item.menuItemName}${item.choices ? ` (${item.choices})` : ""}`).join(", ")}</p>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
