import AuthCard from "../../../components/auth/AuthCard";
import AdminLogin from "../../../components/auth/AdminLogin";

export const metadata = { title: "Admin login", robots: { index: false } };

export default function AdminLoginPage() {
  return (
    <AuthCard title="Admin login" subtitle="We email a one-time code to the admin's inbox. There's no admin password.">
      <AdminLogin />
    </AuthCard>
  );
}
