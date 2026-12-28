"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useState } from "react";
import { BrandLogo, Initials } from "@tapumi-pos/ui";
import { Icon, type IconName } from "@tapumi-pos/ui/Icon";
import { ThemeToggle } from "@tapumi-pos/ui/ThemeToggle";
import { api, header } from "@/lib/api";
import { SessionGate, useSession } from "@/lib/session";

const nav: { group: string; items: { href: string; label: string; icon: IconName; also?: string }[] }[] = [
  {
    group: "",
    items: [
      { href: "/", label: "Dashboard", icon: "home" },
      { href: "/merchants", label: "Merchants", icon: "store", also: "/merchants/detail" },
      { href: "/onboarding", label: "Onboarding", icon: "check" },
      { href: "/devices", label: "Device Health", icon: "device" },
    ],
  },
  {
    group: "Platform",
    items: [
      { href: "/audit", label: "Audit Log", icon: "clock" },
      { href: "/admins", label: "Admins", icon: "team" },
    ],
  },
];

function Shell({ children }: { children: React.ReactNode }) {
  const admin = useSession();
  const path = usePathname().replace(/\/$/, "") || "/";
  const router = useRouter();
  const [open, setOpen] = useState(false);

  async function signOut() {
    await api.POST("/v1/admin/auth/logout", { params: header });
    router.replace("/login/");
  }

  return (
    <div className="shell">
      <nav className="sidebar" aria-label="Navigasi Tapumi POS Admin" data-open={open}>
        <BrandLogo tag="POS Admin" />
        {nav.map((g) => (
          <div key={g.group || "home"} className="nav-section">
            {g.group && <div className="nav-group">{g.group}</div>}
            {g.items.map((n) => (
              <Link
                key={n.href}
                href={n.href}
                className="nav-link"
                aria-current={path === n.href || path === n.also ? "page" : undefined}
                onClick={() => setOpen(false)}
              >
                <Icon name={n.icon} />
                {n.label}
              </Link>
            ))}
          </div>
        ))}
        <div className="sidebar-foot">
          <div className="me">
            <Initials name={admin.name} />
            <div className="grow">
              <div className="list-title">{admin.name}</div>
              <div className="list-sub" title={admin.email}>
                {admin.email}
              </div>
            </div>
          </div>
          <div className="me-actions">
            <ThemeToggle />
            <button type="button" className="btn grow" onClick={signOut}>
              <Icon name="logout" size={18} /> Sign out
            </button>
          </div>
        </div>
      </nav>
      {open && <button type="button" className="scrim" aria-label="Close navigation" onClick={() => setOpen(false)} />}
      <main className="main">
        <div className="topbar" data-empty>
          <button type="button" className="icon-btn menu-toggle" aria-label="Open navigation" onClick={() => setOpen(true)}>
            <Icon name="menu" />
          </button>
        </div>
        {children}
      </main>
    </div>
  );
}

export function AdminShell({ children }: { children: React.ReactNode }) {
  return (
    <SessionGate>
      <Shell>{children}</Shell>
    </SessionGate>
  );
}
