"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import Header from "../layout/Header";
import VendorMenu from "./VendorMenu";
import { api, formatInstant, formatTime } from "../../lib/api";
import { LiveIndicator, useLiveTopic } from "../../lib/liveQueue";
import { FINAL_STATUSES, StatusBadge } from "../../lib/orderStatus";
import { AlertsToggle, useNewOrderAlerts } from "./NewOrderAlerts";
import PickupScanner from "./PickupScanner";

// New orders arrive over the live socket; this slow refresh only covers a
// socket that can't connect at all.
const REFRESH_MS = 60000;

// Whether the browser thinks it has a connection. Starts true so the server
// render and first paint agree; the real value arrives in the effect.
function useOnline() {
  const [online, setOnline] = useState(true);
  useEffect(() => {
    const update = () => setOnline(navigator.onLine);
    update();
    window.addEventListener("online", update);
    window.addEventListener("offline", update);
    return () => {
      window.removeEventListener("online", update);
      window.removeEventListener("offline", update);
    };
  }, []);
  return online;
}

// The next step(s) a vendor can take from each status; mirrors
// OrderStatus.canTransitionTo on the backend.
const ACTIONS = {
  PLACED: [{ to: "ACCEPTED", label: "Accept" }],
  ACCEPTED: [{ to: "READY", label: "Mark ready" }],
  READY: [{ to: "COMPLETED", label: "Picked up" }, { to: "NO_SHOW", label: "No-show", subtle: true }],
  // The auto no-show timer can fire just before a late student turns up.
  NO_SHOW: [{ to: "COMPLETED", label: "Picked up late" }],
};

function OrderCard({ order, onUpdated, onReload, readOnly }) {
  const [busy, setBusy] = useState(false);
  const [confirmingCancel, setConfirmingCancel] = useState(false);
  const [confirmingBlock, setConfirmingBlock] = useState(false);
  const [error, setError] = useState(null);
  const final = FINAL_STATUSES.includes(order.status);
  // Past days are history; only today's orders can still be moved along.
  const locked = final || readOnly;

  async function moveTo(status) {
    setBusy(true);
    setError(null);
    try {
      onUpdated(await api(`/api/vendor/orders/${order.code}/status`, { method: "PATCH", body: { status } }));
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
      setConfirmingCancel(false);
    }
  }

  // Stops pre-orders from this customer at this stall only (30 days, or until
  // lifted). The counter still works for them. A person can have several
  // orders in the list, so reload instead of patching just this card.
  async function setBlocked(blocked) {
    setBusy(true);
    setError(null);
    try {
      await api(`/api/vendor/orders/${order.code}/block`, { method: blocked ? "POST" : "DELETE" });
      await onReload();
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
      setConfirmingBlock(false);
    }
  }

  return (
    <article className={`rounded-2xl border border-[#e5e7e0] bg-white p-4 ${final ? "opacity-60" : ""}`}>
      <div className="mb-2 flex items-start justify-between gap-3">
        <div>
          <p className="font-display text-lg font-bold">#{order.id} · {order.customerName}</p>
          <p className="text-sm text-gray-500">{order.customerContact}</p>
          {order.hostelRoom && <p className="text-sm font-semibold text-[#315c3d]">Find them at: {order.hostelRoom}</p>}
          {order.recentNoShows > 0 && <p className="mt-1 inline-block rounded-full bg-[#FBEDE6] px-2.5 py-0.5 text-xs font-semibold text-[#9a4a3f]">{order.recentNoShows} {order.recentNoShows === 1 ? "order" : "orders"} not collected in the last 30 days</p>}
        </div>
        <StatusBadge status={order.status} />
      </div>
      <ul className="mb-3 text-sm">
        {order.items.map((item, i) => (
          <li key={i}>
            {item.quantity}× {item.menuItemName}
            {/* The student's picks, bold so the counter can't miss them. */}
            {item.choices && <span className="block pl-5 text-[13px] font-bold text-[#163D29]">{item.choices}</span>}
          </li>
        ))}
      </ul>
      {order.noShowAt && <p className="mb-3 text-xs font-semibold text-[#9a4a3f]">Auto no-show at {formatInstant(order.noShowAt)} if not collected</p>}
      <div className="flex flex-wrap items-center gap-2">
        <span className="mr-auto text-sm font-semibold">₹{order.total}</span>
        {!confirmingCancel && !readOnly && (ACTIONS[order.status] ?? []).map((action) => (
          <button
            key={action.to}
            disabled={busy}
            onClick={() => moveTo(action.to)}
            className={action.subtle
              ? "rounded-full border border-[#e5e7e0] px-3 py-2 text-xs font-semibold text-[#9a4a3f] hover:border-[#9a4a3f] disabled:opacity-50"
              : "rounded-full bg-[#0f2419] px-4 py-2 text-xs font-semibold text-white hover:bg-[#1a3827] disabled:opacity-50"}
          >
            {action.label}
          </button>
        ))}
        {!locked && (confirmingCancel ? (
          <>
            <span className="text-xs text-gray-500">Cancel this order?</span>
            <button disabled={busy} onClick={() => moveTo("CANCELLED")} className="rounded-full bg-[#9a4a3f] px-3 py-2 text-xs font-semibold text-white disabled:opacity-50">Yes, cancel</button>
            <button disabled={busy} onClick={() => setConfirmingCancel(false)} className="rounded-full border border-[#e5e7e0] px-3 py-2 text-xs font-semibold">Keep</button>
          </>
        ) : (
          <button disabled={busy} onClick={() => setConfirmingCancel(true)} className="px-2 py-2 text-xs font-semibold text-gray-400 hover:text-[#9a4a3f]">Cancel</button>
        ))}
      </div>
      {order.blockedHere ? (
        <p className="mt-3 flex flex-wrap items-center gap-2 text-xs font-semibold text-[#9a4a3f]">
          Blocked by you from pre-ordering here
          {!readOnly && <button disabled={busy} onClick={() => setBlocked(false)} className="rounded-full border border-[#e5e7e0] px-3 py-1.5 text-[#12180f] hover:border-[#3f6b3a] disabled:opacity-50">Lift block</button>}
        </p>
      ) : !readOnly && (order.status === "NO_SHOW" || order.recentNoShows > 0) && (confirmingBlock ? (
        <div className="mt-3 flex flex-wrap items-center gap-2 text-xs">
          <span className="text-gray-500">Stop pre-orders from {order.customerName} at your stall for 30 days? They can still buy at the counter.</span>
          <button disabled={busy} onClick={() => setBlocked(true)} className="rounded-full bg-[#9a4a3f] px-3 py-1.5 font-semibold text-white disabled:opacity-50">Yes, block</button>
          <button disabled={busy} onClick={() => setConfirmingBlock(false)} className="rounded-full border border-[#e5e7e0] px-3 py-1.5 font-semibold">Keep</button>
        </div>
      ) : (
        <button disabled={busy} onClick={() => setConfirmingBlock(true)} className="mt-3 text-xs font-semibold text-gray-400 hover:text-[#9a4a3f]">Block this customer from pre-ordering</button>
      ))}
      {error && <p className="mt-2 text-xs text-[#9a4a3f]" role="alert">{error}</p>}
    </article>
  );
}

// How many orders one pickup slot takes before checkout turns students away.
function SlotCapacity({ stall, onSaved }) {
  const [value, setValue] = useState(String(stall.slotCapacity));
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);
  const changed = Number(value) !== stall.slotCapacity;

  async function save(event) {
    event.preventDefault();
    setSaving(true);
    setError(null);
    try {
      onSaved(await api("/api/vendor/stall", { method: "PATCH", body: { slotCapacity: Number(value) } }));
    } catch (err) {
      setError(err.message);
    } finally {
      setSaving(false);
    }
  }

  return (
    <form onSubmit={save} className="flex flex-wrap items-center gap-2 text-sm">
      <label htmlFor="slot-capacity" className="text-gray-500">Orders per 15-min slot</label>
      <input id="slot-capacity" type="number" min="1" max="200" required value={value} onChange={(e) => setValue(e.target.value)} className="w-20 rounded-lg border border-[#c9d1c2] bg-white px-2 py-1.5 font-semibold outline-none focus:border-[#3f6b3a] focus:ring-2 focus:ring-[#dbead6]" />
      {changed && <button disabled={saving} className="rounded-full bg-[#0f2419] px-3 py-1.5 text-xs font-semibold text-white hover:bg-[#1a3827] disabled:opacity-50">{saving ? "Saving…" : "Save"}</button>}
      {error && <span className="text-xs text-[#9a4a3f]" role="alert">{error}</span>}
    </form>
  );
}

// The "pause orders" switch: the stall stays open and keeps working through
// the orders it has, but students can't place new ones until it's resumed
// (or midnight, when it resets).
function PauseOrders({ stall, onSaved }) {
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);

  async function toggle() {
    setSaving(true);
    setError(null);
    try {
      onSaved(await api("/api/vendor/stall", { method: "PATCH", body: { ordersPaused: !stall.ordersPaused } }));
    } catch (err) {
      setError(err.message);
    } finally {
      setSaving(false);
    }
  }

  // A big, full-width button at the top of the screen: in a lunch rush the
  // stall needs to hit it with a floury thumb, not hunt for a small pill.
  return (
    <div className="mb-6">
      <button
        type="button"
        role="switch"
        aria-checked={stall.ordersPaused}
        disabled={saving}
        onClick={toggle}
        className={`flex min-h-16 w-full flex-col items-center justify-center rounded-2xl px-4 py-3 text-center disabled:opacity-50 ${stall.ordersPaused ? "bg-[#9a4a3f] text-white hover:bg-[#843f35]" : "bg-[#173725] text-white hover:bg-[#1f4a31]"}`}
      >
        <span className="font-display text-xl font-bold">{stall.ordersPaused ? "Orders paused. Tap to resume" : "Taking orders. Tap to pause"}</span>
        <span className="text-xs opacity-80">{stall.ordersPaused ? "Students can't place new orders. Orders you already have carry on. Resets at midnight." : "Pausing stops new orders only. Orders you already have carry on."}</span>
      </button>
      {error && <p className="mt-2 text-xs text-[#9a4a3f]" role="alert">{error}</p>}
    </div>
  );
}

// Campus date as YYYY-MM-DD, the format <input type="date"> and the API use.
function campusToday() {
  return new Date().toLocaleDateString("en-CA", { timeZone: "Asia/Kolkata" });
}

// A past day at a glance: how it went, and what was actually collected.
function DaySummary({ orders }) {
  const by = (status) => orders.filter((order) => order.status === status);
  const collected = by("COMPLETED");
  const revenue = collected.reduce((sum, order) => sum + Number(order.total), 0);
  const tiles = [["Orders", orders.length], ["Picked up", collected.length], ["No-shows", by("NO_SHOW").length], ["Cancelled", by("CANCELLED").length], ["Collected", `₹${revenue}`]];
  return (
    <div className="mb-6 grid grid-cols-2 gap-3 sm:grid-cols-5">
      {tiles.map(([label, value]) => (
        <div key={label} className="rounded-2xl border border-[#e5e7e0] bg-white p-4">
          <p className="font-display text-2xl font-bold">{value}</p>
          <p className="text-sm text-gray-500">{label}</p>
        </div>
      ))}
    </div>
  );
}

export default function VendorOrders() {
  const router = useRouter();
  const [stall, setStall] = useState(null);
  const [orders, setOrders] = useState(null);
  const [loadError, setLoadError] = useState(null);
  const [showFinished, setShowFinished] = useState(false);
  const [view, setView] = useState("orders");
  const [date, setDate] = useState(campusToday);
  const [lastUpdated, setLastUpdated] = useState(null);
  const online = useOnline();
  const viewingToday = date === campusToday();

  const load = useCallback(() => Promise.all([
    api("/api/vendor/stall"),
    api(date === campusToday() ? "/api/vendor/orders" : `/api/vendor/orders?date=${date}`),
  ]).then(
    ([stallData, orderData]) => {
      setStall(stallData);
      setOrders(orderData);
      setLoadError(null);
      setLastUpdated(new Date());
    },
    (err) => {
      if (err.status === 401 || err.status === 403) {
        router.replace("/vendor/login");
        return;
      }
      setLoadError(err.message);
    },
  ), [router, date]);

  useEffect(() => {
    load();
    const timer = setInterval(load, REFRESH_MS);
    return () => clearInterval(timer);
  }, [load]);

  // Back online: catch up on anything that arrived meanwhile, now, not at the
  // next minute's refresh.
  const wasOnline = useRef(true);
  useEffect(() => {
    if (online && !wasOnline.current) load();
    wasOnline.current = online;
  }, [online, load]);

  // The public queue topic carries no names or phone numbers, so a push is
  // only a cue to reload the full list through the logged-in vendor API.
  const connected = useLiveTopic(stall && viewingToday ? `/topic/stalls/${stall.id}/queue` : null, { onMessage: load, onConnect: load });
  const alerts = useNewOrderAlerts(orders, viewingToday);

  function handleUpdated(updated) {
    setOrders((current) => current.map((order) => (order.id === updated.id ? updated : order)));
  }

  async function refreshStall() {
    try {
      setStall(await api("/api/vendor/stall"));
      setLoadError(null);
    } catch (err) {
      setLoadError(err.message);
    }
  }

  const active = orders?.filter((order) => !FINAL_STATUSES.includes(order.status)) ?? [];
  const finished = orders?.filter((order) => FINAL_STATUSES.includes(order.status)) ?? [];
  // A past day is history: show everything, read-only.
  const visible = showFinished || !viewingToday ? orders ?? [] : active;

  const bySlot = new Map();
  for (const order of visible) {
    const key = order.pickupTime ?? "none";
    if (!bySlot.has(key)) bySlot.set(key, []);
    bySlot.get(key).push(order);
  }

  const count = (status) => active.filter((order) => order.status === status).length;

  return (
    <>
      <Header />
      <main className="mx-auto w-full max-w-4xl px-4 py-8 pb-16 sm:px-6">
        <nav className="mb-7 flex gap-2" aria-label="Vendor sections">
          {[['orders', "Today's orders"], ['menu', "Manage menu"]].map(([id, label]) => (
            <button key={id} onClick={() => setView(id)} className={`rounded-full px-4 py-2 text-sm font-semibold ${view === id ? "bg-[#173725] text-white" : "bg-white text-[#477355] ring-1 ring-[#dce6d8] hover:bg-[#f3f7f1]"}`}>{label}</button>
          ))}
        </nav>
        {view === "menu" && stall && <VendorMenu stall={stall} onChanged={refreshStall} />}
        {view === "orders" && <>
        <div className="mb-6">
          <div className="mb-1 flex flex-wrap items-center justify-between gap-3">
            <h1 className="font-display text-3xl font-bold tracking-tight">{viewingToday ? "Today's orders" : `Orders on ${new Date(`${date}T12:00:00`).toLocaleDateString("en-IN", { weekday: "short", day: "numeric", month: "short" })}`}</h1>
            <label className="flex items-center gap-2 text-sm text-gray-500">
              <span>Day</span>
              <input type="date" value={date} max={campusToday()} onChange={(e) => e.target.value && setDate(e.target.value)} className="rounded-lg border border-[#c9d1c2] bg-white px-2 py-1.5 text-[#12180f] outline-none focus:border-[#3f6b3a]" />
              {!viewingToday && <button type="button" className="font-semibold text-[#3f6b3a] hover:underline" onClick={() => setDate(campusToday())}>Back to today</button>}
            </label>
          </div>
          <p className="text-gray-500">{stall ? stall.name : "Loading…"} · ready orders not collected within 15 minutes become no-shows</p>
          {viewingToday && (
            <div className="mt-3 flex flex-wrap items-center justify-between gap-3">
              <div className="flex flex-wrap items-center gap-4">
                {stall && <SlotCapacity key={stall.slotCapacity} stall={stall} onSaved={setStall} />}
                {stall && <AlertsToggle alerts={alerts} />}
              </div>
              {stall && <LiveIndicator connected={connected} />}
            </div>
          )}
        </div>

        {viewingToday && stall && <PauseOrders stall={stall} onSaved={setStall} />}

        {viewingToday && (!online || loadError) && (
          <div role="alert" className="mb-6 rounded-2xl bg-[#9a4a3f] px-4 py-4 text-white">
            <p className="font-display text-xl font-bold">{online ? "Can't reach MealDeck" : "You're offline"}</p>
            <p className="text-sm">New orders may not show up until the connection is back. Check wifi or switch to mobile data.{lastUpdated && ` Last updated ${lastUpdated.toLocaleTimeString("en-US", { timeZone: "Asia/Kolkata", hour: "numeric", minute: "2-digit" })}.`}</p>
            {online && loadError && <p className="mt-1 text-xs opacity-80">{loadError}</p>}
          </div>
        )}
        {!viewingToday && loadError && <p className="mb-6 rounded-xl bg-[#fbe9e7] px-4 py-3 text-sm text-[#9a4a3f]">{loadError}</p>}

        {orders && (
          <>
            {!viewingToday && <DaySummary orders={orders} />}
            {viewingToday && <PickupScanner onPickedUp={handleUpdated} />}
            {viewingToday && <div className="mb-6 grid grid-cols-3 gap-2 sm:gap-3">
              {[["To accept", count("PLACED")], ["Preparing", count("ACCEPTED")], ["Ready", count("READY")]].map(([label, value]) => (
                <div key={label} className="rounded-2xl border border-[#e5e7e0] bg-white p-3 sm:p-4">
                  <p className="font-display text-2xl font-bold">{value}</p>
                  <p className="text-sm text-gray-500">{label}</p>
                </div>
              ))}
            </div>}

            {visible.length === 0 && <p className="rounded-2xl bg-white px-4 py-8 text-center text-gray-500">{orders.length === 0 ? (viewingToday ? "No pre-orders yet today." : "No orders that day.") : "All caught up. No open orders."}</p>}

            {[...bySlot.entries()].map(([time, slotOrders]) => (
              <section key={time} className="mb-6">
                <h2 className="font-display mb-2 text-lg font-bold">{time === "none" ? "No pickup time" : `Pickup ${formatTime(time)}`}</h2>
                <div className="grid gap-3 sm:grid-cols-2">
                  {slotOrders.map((order) => <OrderCard key={order.id} order={order} onUpdated={handleUpdated} onReload={load} readOnly={!viewingToday} />)}
                </div>
              </section>
            ))}

            {viewingToday && finished.length > 0 && (
              <button className="text-sm font-semibold text-[#3f6b3a] hover:underline" onClick={() => setShowFinished((value) => !value)}>
                {showFinished ? "Hide finished orders" : `Show ${finished.length} finished order${finished.length === 1 ? "" : "s"}`}
              </button>
            )}
          </>
        )}
        </>}
      </main>
    </>
  );
}
