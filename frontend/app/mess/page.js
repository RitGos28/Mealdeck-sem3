import MessPage from "../../components/student/mess/MessPage";
import { baseOpenGraph } from "../../lib/seo";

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

export default function Mess() {
  return <MessPage />;
}
