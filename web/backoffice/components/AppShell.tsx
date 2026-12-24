"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { api } from "@/lib/api";
import { SessionGate, useSession, webClient } from "@/lib/session";

const nav = [
  { href: "/", label: "Overview" },
  { href: "/reports/", label: "Reports" },
  { href: "/menu/", label: "Menu" },
  { href: "/team/", label: "Team" },
  { href: "/devices/", label: "Devices" },
  { href: "/settings/", label: "Settings" },
];

function Header() {
  const session = useSession();
  const pathname = usePathname();
  const router = useRouter();

  async function signOut() {
    await api.POST("/v1/auth/logout", { params: { header: webClient } });
    router.replace("/login/");
  }

  return (
    <header className="topbar">
      <div className="brand">
        <strong>Tapumi POS</strong>
        <span className="muted">{session.merchant.name}</span>
      </div>
      <nav>
        {nav.map((n) => (
          <Link key={n.href} href={n.href} aria-current={pathname === n.href ? "page" : undefined}>
            {n.label}
          </Link>
        ))}
      </nav>
      <div className="account">
        <span className="muted">{session.owner.email}</span>
        <button type="button" className="ghost" onClick={signOut}>
          Sign out
        </button>
      </div>
    </header>
  );
}

export function AppShell({ children, wide = false }: { children: React.ReactNode; wide?: boolean }) {
  return (
    <SessionGate>
      <Header />
      <main className={wide ? "page wide" : "page"}>{children}</main>
    </SessionGate>
  );
}
