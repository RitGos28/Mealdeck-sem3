import MessPage from "../../components/student/mess/MessPage";
import { baseOpenGraph } from "../../lib/seo";

const BACKEND_URL = process.env.BACKEND_INTERNAL_URL ?? "http://localhost:8080";

// Today's menu goes into the page itself, so it shows without a loading step
// and search engines can read it. If the backend is slow or down, the page
// still loads and the browser fetches the menu as before.
async function getToday() {
  try {
    const res = await fetch(`${BACKEND_URL}/api/mess/today`, { cache: "no-store", signal: AbortSignal.timeout(3000) });
    return res.ok ? await res.json() : null;
  } catch {
    return null;
  }
}

export const metadata = {
  title: "Bennett University mess menu today",
  description:
    "Bennett University's hostel mess menu for breakfast, lunch, snacks and dinner, added by students when they have it. Student-built, not official.",
  alternates: { canonical: "/mess" },
  openGraph: {
    ...baseOpenGraph,
    title: "Bennett University mess menu today · MealDeck",
    description: "Bennett University's hostel mess menu, added by students when they have it. Student-built, not official.",
    url: "/mess",
  },
};

export default async function Mess() {
  return <MessPage initialData={await getToday()} />;
}
