"use client";

import { useEffect, useRef, useState } from "react";
import { api } from "../../lib/api";

const CODE = /^[2-9A-HJKMNP-Z]{12}$/;

function codeFrom(value) {
  return value.trim().replace(/^MEALDECK:/i, "").toUpperCase();
}

// BarcodeDetector is available in current Chrome/Android browsers. Counter
// laptops that do not expose it still have the same secure manual-code path.
export default function PickupScanner({ onPickedUp }) {
  const video = useRef(null);
  const stream = useRef(null);
  const timer = useRef(null);
  const detector = useRef(null);
  const [supported] = useState(() => typeof window !== "undefined" && "BarcodeDetector" in window && !!navigator.mediaDevices?.getUserMedia);
  const [scanning, setScanning] = useState(false);
  const [manualCode, setManualCode] = useState("");
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState(null);

  useEffect(() => {
    return () => stop();
    // stop is intentionally stable enough for unmount; camera ownership is
    // held in refs rather than state.
  }, []);

  function stop() {
    if (timer.current) window.clearInterval(timer.current);
    timer.current = null;
    stream.current?.getTracks().forEach((track) => track.stop());
    stream.current = null;
    setScanning(false);
  }

  async function collect(value) {
    const code = codeFrom(value);
    if (!CODE.test(code)) {
      setMessage({ error: "That is not a valid MealDeck pickup code." });
      return;
    }
    setBusy(true);
    setMessage(null);
    try {
      const order = await api(`/api/vendor/orders/${code}/status`, { method: "PATCH", body: { status: "COMPLETED" } });
      onPickedUp(order);
      setManualCode("");
      stop();
      setMessage({ success: `Order #${order.id} marked picked up.` });
    } catch (error) {
      setMessage({ error: error.message });
    } finally {
      setBusy(false);
    }
  }

  async function start() {
    setMessage(null);
    try {
      detector.current ??= new window.BarcodeDetector({ formats: ["qr_code"] });
      stream.current = await navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: "environment" } }, audio: false });
      video.current.srcObject = stream.current;
      await video.current.play();
      setScanning(true);
      timer.current = window.setInterval(async () => {
        if (busy || !video.current || video.current.readyState < 2) return;
        const codes = await detector.current.detect(video.current).catch(() => []);
        if (codes[0]?.rawValue) collect(codes[0].rawValue);
      }, 450);
    } catch {
      stop();
      setMessage({ error: "Camera access was unavailable. Enter the pickup code instead." });
    }
  }

  return (
    <section className="mb-5 rounded-2xl border border-[#dce6d8] bg-[#f3f7f1] p-4" aria-label="QR pickup scanner">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="font-display text-lg font-bold">QR pickup</h2>
          <p className="text-sm text-gray-600">Scan a ready customer&apos;s pass to mark it collected.</p>
        </div>
        {supported && <button type="button" disabled={busy} onClick={scanning ? stop : start} className="rounded-full bg-[#0f2419] px-4 py-2 text-xs font-semibold text-white hover:bg-[#1a3827] disabled:opacity-50">{scanning ? "Stop camera" : "Scan QR code"}</button>}
      </div>
      {scanning && <video ref={video} muted playsInline className="mt-4 max-h-64 w-full rounded-xl bg-black object-cover" />}
      <form className="mt-3 flex flex-wrap gap-2" onSubmit={(event) => { event.preventDefault(); collect(manualCode); }}>
        <label className="sr-only" htmlFor="pickup-code">Pickup code</label>
        <input id="pickup-code" value={manualCode} onChange={(event) => setManualCode(event.target.value)} placeholder="Or enter 12-character code" className="min-w-0 flex-1 rounded-lg border border-[#c9d1c2] bg-white px-3 py-2 font-mono text-sm uppercase outline-none focus:border-[#3f6b3a]" />
        <button disabled={busy || !manualCode.trim()} className="rounded-full border border-[#3f6b3a] px-4 py-2 text-xs font-semibold text-[#315c3d] hover:bg-white disabled:opacity-50">{busy ? "Checking…" : "Mark picked up"}</button>
      </form>
      {message?.success && <p className="mt-3 text-sm font-semibold text-[#315c3d]" role="status">{message.success}</p>}
      {message?.error && <p className="mt-3 text-sm font-semibold text-[#9a4a3f]" role="alert">{message.error}</p>}
    </section>
  );
}
