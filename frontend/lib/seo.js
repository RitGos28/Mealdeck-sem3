// Shared Open Graph fields. A page that sets its own `openGraph` replaces
// the layout's object wholesale (Next doesn't deep-merge it), so pages
// spread this in to keep the card image, site name, type and locale.
export const SITE_URL = "https://mealdeck.in";

export const SITE_DESCRIPTION =
  "Menus and prices from Bennett University campus food stalls in one place, plus the day's mess menu when students add it. Student-built, not an official university service.";

export const baseOpenGraph = {
  type: "website",
  siteName: "MealDeck",
  locale: "en_IN",
  images: [{ url: "/opengraph-image.png", width: 1200, height: 630, alt: "MealDeck: menus and prices from Bennett University campus food stalls. Student-built, not official." }],
};
