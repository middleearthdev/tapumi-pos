"use client";

import Image from "next/image";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { Icon } from "@tapumi-pos/ui/Icon";
import { Badge, Empty, Kpi } from "@tapumi-pos/ui";
import { api } from "@/lib/api";
import { businessToday } from "@/lib/dates";
import { formatRupiah } from "@tapumi-pos/ui/format";
import { useOutletSelection, type Outlet } from "@/lib/outlets";
import { useSession } from "@/lib/session";

const editionLabel: Record<Outlet["edition"], string> = { counter: "Counter", table: "Table", bakery: "Bakery" };

function Today({ outlet }: { outlet: Outlet }) {
  const today = businessToday(outlet);
  const [totals, setTotals] = useState<components["schemas"]["SalesTotals"] | null>(null);
  useEffect(() => {
    let active = true;
    api
      .GET("/v1/backoffice/reports/summary", { params: { query: { from: today, to: today } } })
      .then(({ data }) => active && setTotals(data?.current ?? null))
      .catch(() => undefined);
    return () => {
      active = false;
    };
  }, [today]);

  const show = (pick: (t: components["schemas"]["SalesTotals"]) => string) => (totals ? pick(totals) : "–");
  return (
    <section className="stack">
      <div className="page-head">
        <h2>Hari ini</h2>
        <Link href="/reports">Open reports</Link>
      </div>
      <div className="grid-kpi">
        <Kpi icon="wallet" tone="purple" label="Diterima setelah refund" value={show((t) => formatRupiah(t.received))} />
        <Kpi icon="file" tone="blue" label="Transaksi" value={show((t) => t.orders.toLocaleString("id-ID"))} />
        <Kpi icon="chart" tone="green" label="Rata-rata per transaksi" value={show((t) => formatRupiah(t.average))} />
        <Kpi icon="refresh" tone="orange" label="Void dan refund" value={show((t) => `${t.voids} void, ${t.refunds} refund`)} />
      </div>
    </section>
  );
}

export default function OverviewPage() {
  const session = useSession();
  const { outlets, select } = useOutletSelection();
  const router = useRouter();

  return (
    <div className="stack">
      <section className="hero">
        <div className="grow">
          <h1>Halo, {session.owner.name}</h1>
          <p>Ini ringkasan {session.merchant.name} hari ini.</p>
        </div>
        <Image src="/mascot/tapumi-wave.png" alt="Maskot Tapumi melambai" width={120} height={120} priority />
      </section>
      {outlets.length === 0 ? (
        <section className="card">
          <Empty mascot="laptop">Belum ada outlet. Hubungi tim Tapumi untuk menambah outlet.</Empty>
        </section>
      ) : (
        <>
          <Today outlet={outlets[0]} />
          <h2>Outlets</h2>
          <div className="grid-cards">
            {outlets.map((o) => (
              <section key={o.id} className="card">
                <div className="card-head">
                  <h2>{o.name}</h2>
                  <Badge>{editionLabel[o.edition]}</Badge>
                </div>
                <p className="muted">
                  {o.taxLabel} {(o.taxRateBp / 100).toLocaleString("id-ID")}% · hari bisnis mulai {o.businessDayStartsAt}
                </p>
                <div className="actions" style={{ marginTop: 14 }}>
                  {[
                    { href: "/menu", label: "Menu", icon: "coffee" as const },
                    { href: "/settings", label: "Settings", icon: "sliders" as const },
                  ].map((l) => (
                    <button
                      key={l.href}
                      type="button"
                      className="btn btn-sm"
                      onClick={() => {
                        select(o.id);
                        router.push(l.href);
                      }}
                    >
                      <Icon name={l.icon} size={16} /> {l.label}
                    </button>
                  ))}
                </div>
              </section>
            ))}
          </div>
        </>
      )}
    </div>
  );
}
