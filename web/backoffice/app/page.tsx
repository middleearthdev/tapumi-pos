"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { AppShell } from "@/components/AppShell";
import { api } from "@/lib/api";
import { useSession } from "@/lib/session";
import { ApiStatus } from "./ApiStatus";

type Outlet = components["schemas"]["OutletSettings"];

const editionLabel: Record<Outlet["edition"], string> = { counter: "Counter", table: "Table", bakery: "Bakery" };

function Overview() {
  const session = useSession();
  const [outlets, setOutlets] = useState<Outlet[] | null>(null);

  useEffect(() => {
    api.GET("/v1/backoffice/outlets").then(({ data }) => setOutlets(data?.items ?? []));
  }, []);

  return (
    <>
      <h1>Overview</h1>
      <p className="muted">Halo, {session.owner.name}. Ini outlet di {session.merchant.name}.</p>
      {outlets === null ? (
        <p className="muted">Memuat outlet…</p>
      ) : outlets.length === 0 ? (
        <p className="muted">Belum ada outlet. Hubungi tim Tapumi untuk menambah outlet.</p>
      ) : (
        <ul className="cards">
          {outlets.map((o) => (
            <li key={o.id} className="card">
              <h2>{o.name}</h2>
              <p className="muted">
                Edisi {editionLabel[o.edition]} · {o.taxLabel} {o.taxRateBp / 100}% · hari bisnis mulai {o.businessDayStartsAt}
              </p>
              <Link href={`/settings/?outlet=${o.id}`}>Tax & service</Link>
            </li>
          ))}
        </ul>
      )}
      <ApiStatus />
    </>
  );
}

export default function OverviewPage() {
  return (
    <AppShell>
      <Overview />
    </AppShell>
  );
}
