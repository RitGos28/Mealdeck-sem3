import { cache, Suspense } from "react";
import MenuExperience from "../components/MealDeckApp";
import MenuSkeleton from "../components/MenuSkeleton";
import MenuUnavailable from "../components/MenuUnavailable";
import demoStalls from "../data/demoMenu";
import { baseOpenGraph } from "../lib/seo";

// Server component: fetches the backend directly, same pattern
// mealdeck_deployed/frontend documents (BACKEND_INTERNAL_URL). No client
// fetch, no loading spinner needed for the initial page load.
const BACKEND_URL = process.env.BACKEND_INTERNAL_URL ?? "http://localhost:8080";

// cache(): generateMetadata and the page share one fetch per request.
export const getStalls = cache(async () => {
  const res = await fetch(`${BACKEND_URL}/api/stalls`, { cache: "no-store" });
  if (!res.ok) throw new Error(`Backend returned ${res.status}`);
  return res.json();
});

// A stall view (/?stall=3) gets its own title, description and canonical,
// so a search for "<stall> menu Bennett" can land on that stall. Other
// params (?craving=, ?q=) fall back to the home page's canonical.
export async function generateMetadata({ searchParams }) {
  const stallId = (await searchParams)?.stall;
  if (!stallId) return { alternates: { canonical: "/" } };
  let stall;
  try {
    stall = (await getStalls()).find((s) => String(s.id) === String(stallId));
  } catch {
    return {};
  }
  // An unknown id renders the home page: keep that copy out of the index.
  if (!stall) return { alternates: { canonical: "/" }, robots: { index: false } };
  const title = `${stall.name} menu & prices, Bennett University`;
  const description = `${stall.items.length} dishes with prices from ${stall.name} on the Bennett University campus. Student-built, not an official university service.`;
  const url = `/?stall=${stall.id}`;
  // absolute: a layout's title template only reaches child segments, not this page.
  return {
    title: { absolute: `${title} · MealDeck` },
    description,
    alternates: { canonical: url },
    openGraph: { ...baseOpenGraph, title: `${title} · MealDeck`, description, url },
  };
}

const websiteJsonLd = {
  "@context": "https://schema.org",
  "@type": "WebSite",
  name: "MealDeck",
  url: "https://mealdeck.in/",
  description: "Student-built menu guide for Bennett University campus food stalls. Not an official university service.",
};

export default async function MenuPage() {
  let stalls = [];
  let demoMode = false;

  try {
    stalls = await getStalls();
  } catch (error) {
    console.error("Couldn't load the stalls:", error);
    // Sample stalls are for working on the frontend without the backend.
    // Students must never see them: the dishes and prices are made up.
    if (process.env.NODE_ENV !== "development") return <MenuUnavailable />;
    stalls = demoStalls;
    demoMode = true;
  }

  // MenuExperience reads the view from the URL (useSearchParams).
  return (
    <>
    <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: JSON.stringify(websiteJsonLd) }} />
    <Suspense fallback={<MenuSkeleton />}>
      <MenuExperience stalls={stalls} demoMode={demoMode} />
    </Suspense>
    </>
  );
}
