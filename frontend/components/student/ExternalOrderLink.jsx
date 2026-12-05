// A stall that takes orders on its own app or site (Domino's, Subway,
// Greenox): MealDeck shows its menu for reference and sends students to
// that link to order. The admin sets the link and its name.

export function externalOrderName(stall) {
  return stall.externalOrderName || "its own app";
}

export default function ExternalOrderLink({ stall, className = "" }) {
  if (!stall.externalOrderUrl) return null;
  return (
    <a
      href={stall.externalOrderUrl}
      target="_blank"
      rel="noopener noreferrer"
      className={`flex h-12 items-center justify-center gap-1.5 rounded-full bg-deck px-5 font-semibold text-white transition-colors hover:bg-deck-hover ${className}`}
    >
      Order on {externalOrderName(stall)}
      <span aria-hidden="true">↗</span>
      <span className="sr-only">(opens outside MealDeck)</span>
    </a>
  );
}
