import AuthCard from "../../components/auth/AuthCard";
import StudentAuth from "../../components/auth/StudentAuth";
import { safeNext } from "../../lib/safeNext";

export const metadata = { title: "Log in", robots: { index: false } };

export default async function LoginPage({ searchParams }) {
  const { next, mode } = await searchParams;
  return (
    <AuthCard title="Student login" subtitle="Log in with your Bennett email to report sold-out dishes, and to pre-order at stalls that take pre-orders.">
      <StudentAuth next={safeNext(next)} initialMode={mode === "forgot" ? "reset" : "login"} />
    </AuthCard>
  );
}
