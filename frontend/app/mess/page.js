import MessPage from "../../components/student/mess/MessPage";

export const metadata = {
  title: "Bennett University mess menu today",
  description:
    "Today's Bennett University hostel mess menu for breakfast, lunch, snacks and dinner, copied in by hostellers. Student-built, not official.",
  alternates: { canonical: "/mess" },
  openGraph: {
    title: "Bennett University mess menu today · MealDeck",
    description: "Today's Bennett University hostel mess menu, copied in by hostellers. Student-built, not official.",
    url: "/mess",
  },
};

export default function Mess() {
  return <MessPage />;
}
