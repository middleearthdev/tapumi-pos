"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { Fragment, useEffect, useState } from "react";
import { api } from "@/lib/api";
import { OutletProvider, useOutletSelection } from "@/lib/outlets";
import { SessionGate, useSession, webClient } from "@/lib/session";
import { Icon, type IconName } from "@tapumi-pos/ui/Icon";
import { ThemeToggle } from "@tapumi-pos/ui/ThemeToggle";
import { BrandLogo, Initials } from "@tapumi-pos/ui";

type NavItem = { href: string; label: string; icon: IconName };

// Outlet pages follow the outlet picked in the top bar; the others cover the whole business.
const nav: { group: string; items: NavItem[] }[] = [
  {
    group: "",
    items: [
      { href: "/", label: "Overview", icon: "home" },
      { href: "/reports", label: "Reports", icon: "chart" },
    ],
  },
  {
    group: "Outlet",
    items: [
      { href: "/menu", label: "Menu", icon: "coffee" },
      { href: "/cashiers", label: "Cashiers & Devices", icon: "device" },
      { href: "/settings", label: "Settings", icon: "sliders" },
    ],
  },
  { group: "Business", items: [{ href: "/team", label: "Team", icon: "team" }] },
];
const outletPaths = nav.find((g) => g.group === "Outlet")!.items.map((i) => i.href);

function useServerDown(): boolean {
  const [down, setDown] = useState(false);
  useEffect(() => {
    let active = true;
    api
      .GET("/v1/health")
      .then(({ data }) => active && setDown(data?.status !== "ok"))
      .catch(() => active && setDown(true));
    return () => {
      active = false;
    };
  }, []);
  return down;
}

function Shell({ children }: { children: React.ReactNode }) {
  const session = useSession();
  const { outlets, outlet, select } = useOutletSelection();
  const path = usePathname().replace(/\/$/, "") || "/";
  const router = useRouter();
  const [open, setOpen] = useState(false);
  const down = useServerDown();
  const outletPage = outletPaths.includes(path);

  async function signOut() {
    await api.POST("/v1/auth/logout", { params: { header: webClient } });
    router.replace("/login/");
  }

  return (
    <div className="shell">
      <nav className="sidebar" aria-label="Navigasi Tapumi POS" data-open={open}>
        <BrandLogo />
        {nav.map((g) => (
          <div key={g.group || "home"} className="nav-section">
            {g.group && <div className="nav-group">{g.group}</div>}
            {g.items.map((n) => (
              <Link key={n.href} href={n.href} className="nav-link" aria-current={path === n.href ? "page" : undefined} onClick={() => setOpen(false)}>
                <Icon name={n.icon} />
                {n.label}
              </Link>
            ))}
          </div>
        ))}
        <div className="sidebar-foot">
          <Link href="/help/" className="nav-link">
            <Icon name="info" />
            Help
          </Link>
          <div className="env" data-down={down || undefined}>
            <b>{session.merchant.name}</b>
            {down && <span className="error small">Server tidak bisa dihubungi</span>}
          </div>
          <div className="me">
            <Initials name={session.owner.name} />
            <div className="grow">
              <div className="list-title">{session.owner.name}</div>
              <div className="list-sub" title={session.owner.email}>
                {session.owner.email}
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
        <div className="topbar" data-empty={!outletPage || !outlet || undefined}>
          <button type="button" className="icon-btn menu-toggle" aria-label="Open navigation" onClick={() => setOpen(true)}>
            <Icon name="menu" />
          </button>
          {outletPage && outlet && (
            <label className="outlet-switch">
              <Icon name="store" />
              <span className="sr">Outlet</span>
              <select value={outlet.id} onChange={(e) => select(e.target.value)}>
                {outlets.map((o) => (
                  <option key={o.id} value={o.id}>
                    {o.name}
                  </option>
                ))}
              </select>
            </label>
          )}
        </div>
        {/* switching outlet remounts the page so no form or list of the old outlet stays */}
        <Fragment key={outlet?.id}>{children}</Fragment>
      </main>
    </div>
  );
}

export function AppShell({ children }: { children: React.ReactNode }) {
  return (
    <SessionGate>
      <OutletProvider>
        <Shell>{children}</Shell>
      </OutletProvider>
    </SessionGate>
  );
}
