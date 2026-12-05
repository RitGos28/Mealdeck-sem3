import { getStalls } from "./page";

// Served at /sitemap.xml. Lists the pages worth finding from a search:
// the home page, each stall's menu view, the mess menu and the privacy notice.
// Rebuilt per request so a new stall shows up without a deploy.
export const dynamic = "force-dynamic";

const SITE = "https://mealdeck.in";

export default async function sitemap() {
  let stalls = [];
  try {
    stalls = await getStalls();
  } catch {
    // Backend down: still list the fixed pages.
  }
  return [
    { url: `${SITE}/`, changeFrequency: "daily", priority: 1 },
    { url: `${SITE}/mess`, changeFrequency: "daily", priority: 0.8 },
    ...stalls.map((stall) => ({
      url: `${SITE}/?stall=${stall.id}`,
      changeFrequency: "weekly",
      priority: 0.7,
    })),
    { url: `${SITE}/privacy`, changeFrequency: "yearly", priority: 0.2 },
  ];
}
