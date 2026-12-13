import PassportPage from "../../../components/student/passport/PassportPage";

export const metadata = { title: "Food passport", robots: { index: false } };

export default async function Page({ searchParams }) {
  const { stall } = await searchParams;
  return <PassportPage stallId={stall ?? null} />;
}
