"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { api } from "../../lib/api";

// "Report out of stock" for one menu item. Reporting needs a student login.
// onReported: demo mode has no backend, so the caller marks it sold out.
export default function ReportSoldOut({ item, demoMode, onReported, className = "" }) {
  const router = useRouter();
  const [reporting, setReporting] = useState(false);
  const [message, setMessage] = useState(null);

  async function report(event) {
    event.stopPropagation();
    if (demoMode) {
      if (onReported) onReported();
      else setMessage("Sample data: nothing was sent.");
      return;
    }
    setReporting(true);
    setMessage(null);
    try {
      await api(`/api/menu-items/${item.id}/report`, { method: "POST" });
      setMessage("Thanks, reported.");
      router.refresh();
    } catch (err) {
      if (err.status === 401 || err.status === 403) {
        router.push("/login?next=/");
        return;
      }
      setMessage(err.message);
    } finally {
      setReporting(false);
    }
  }

  return (
    <>
      <button type="button" className={`text-xs text-muted underline-offset-2 hover:text-ink hover:underline disabled:cursor-default disabled:opacity-60 ${className}`} disabled={reporting} onClick={report}>
        {reporting ? "Reporting…" : "Report out of stock"}
      </button>
      {message && <p className="pop mt-0.5 w-full text-xs text-muted" role="status">{message}</p>}
    </>
  );
}
