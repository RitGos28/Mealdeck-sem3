"use client";

import { useRouter } from "next/navigation";
import { useTransition } from "react";
import StudentShell from "./student/StudentShell";

// The home page when the stall list can't be read.
export default function MenuUnavailable() {
  const router = useRouter();
  const [trying, startTrying] = useTransition();
  return (
    <StudentShell active="menu" band={<h1 className="mt-5 font-serif text-3xl leading-tight">Menu</h1>} ordersOpen={false}>
      <div role="alert" className="px-4 py-10 text-center">
        <h2 className="font-serif text-2xl leading-tight text-ink">Couldn&apos;t load the menus</h2>
        <p className="mx-auto mt-1.5 max-w-sm text-sm text-muted">MealDeck&apos;s server didn&apos;t answer. Give it a minute and try again.</p>
        <button type="button" aria-disabled={trying} onClick={() => { if (!trying) startTrying(() => router.refresh()); }} className="mt-5 inline-flex h-12 min-w-36 items-center justify-center rounded-full bg-deck px-6 font-semibold text-white hover:bg-deck-hover">
          {trying ? "Trying again…" : "Try again"}
        </button>
      </div>
    </StudentShell>
  );
}
