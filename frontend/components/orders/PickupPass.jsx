"use client";

import { QRCodeSVG } from "qrcode.react";

// The code remains the server-side authority: a vendor must still be logged
// in and the order must belong to their stall before it can be collected.
export default function PickupPass({ order }) {
  const value = `MEALDECK:${order.code}`;

  return (
    <section className="mt-5 rounded-2xl border border-dashed border-field bg-mint/40 p-4" aria-label="Pickup QR code">
      <div className="flex flex-wrap items-center gap-4">
        <QRCodeSVG value={value} size={112} level="M" includeMargin title={`Pickup code for order ${order.id}`} />
        <div className="min-w-0 flex-1">
          <p className="font-semibold text-ink">Pickup pass</p>
          <p className="mt-1 text-sm text-muted">Show this QR code at the counter once your order is ready.</p>
          <p className="mt-2 font-mono text-xs font-semibold tracking-[0.16em] text-ink">{order.code}</p>
        </div>
      </div>
    </section>
  );
}
