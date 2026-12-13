import AuthCard from "../../../components/auth/AuthCard";
import AuthForm from "../../../components/auth/AuthForm";
import Field from "../../../components/auth/Field";
import NotOfficial from "../../../components/layout/NotOfficial";

export const metadata = { title: "Vendor login", robots: { index: false } };

export default function VendorLoginPage() {
  return (
    <AuthCard title="Vendor login" subtitle="See and manage today's pre-orders for your stall.">
      <AuthForm endpoint="/api/auth/vendor/login" submitLabel="Log in" redirectTo="/vendor">
        <Field label="Email" name="email" type="email" autoComplete="username" required />
        <Field label="Password" name="password" type="password" autoComplete="current-password" required />
      </AuthForm>
      <NotOfficial className="mt-4 text-gray-500" />
    </AuthCard>
  );
}
