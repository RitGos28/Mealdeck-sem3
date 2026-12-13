import VendorOrders from "../../components/vendor/VendorOrders";

export const metadata = { title: "Today's orders", robots: { index: false } };

export default function VendorPage() {
  return <VendorOrders />;
}
