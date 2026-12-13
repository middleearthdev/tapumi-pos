import { ApiStatus } from "./ApiStatus";

export default function OverviewPage() {
  return (
    <main style={{ maxWidth: 720, margin: "0 auto", padding: "48px 24px" }}>
      <h1 style={{ color: "var(--primary)", marginTop: 0 }}>Overview</h1>
      <p style={{ color: "var(--muted)" }}>
        Backoffice Tapumi POS sedang disiapkan. Menu, perangkat kasir, staf, dan laporan akan muncul di sini.
      </p>
      <ApiStatus />
    </main>
  );
}
