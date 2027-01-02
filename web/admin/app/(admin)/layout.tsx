import { SuccessHost } from "@tapumi-pos/ui/success";
import { AdminShell } from "@/components/AdminShell";

export default function AdminLayout({ children }: { children: React.ReactNode }) {
  return (
    <>
      <AdminShell>{children}</AdminShell>
      <SuccessHost />
    </>
  );
}
