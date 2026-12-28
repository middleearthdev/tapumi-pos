"use client";

import Link from "next/link";
import { useState } from "react";
import { Empty, Loading, PageHeader, Tabs } from "@tapumi-pos/ui";
import { formatDateTime } from "@tapumi-pos/ui/format";
import { Checklist, OnboardingPill } from "@/components/Checklist";
import { api } from "@/lib/api";
import { useLoad } from "@/lib/useLoad";

type View = "open" | "stuck" | "done";

export default function OnboardingPage() {
  const { data, failed } = useLoad(() => api.GET("/v1/admin/onboarding"));
  const [view, setView] = useState<View>("open");
  const all = data?.items ?? [];
  const of = (v: View) => all.filter(({ outlet: { onboarding: o } }) => (v === "open" ? !o.complete : v === "stuck" ? o.stuck : o.complete));
  const shown = of(view);

  return (
    <>
      <PageHeader title="Onboarding" sub="Persiapan setiap outlet sampai penjualan pertama. Macet berarti belum lengkap lebih dari 7 hari." />
      {failed ? (
        <Empty>Onboarding tidak bisa dimuat. Muat ulang halaman.</Empty>
      ) : !data ? (
        <Loading>Memuat onboarding…</Loading>
      ) : (
        <>
          <Tabs
            label="Onboarding"
            value={view}
            onChange={setView}
            tabs={[
              { id: "open", label: `In progress (${of("open").length})` },
              { id: "stuck", label: `Stuck (${of("stuck").length})` },
              { id: "done", label: `Done (${of("done").length})` },
            ]}
          />
          <section className="card">
            {shown.length === 0 && <Empty>{view === "done" ? "Belum ada outlet yang lengkap." : view === "stuck" ? "Tidak ada outlet yang macet." : "Semua outlet sudah lengkap."}</Empty>}
            <ul className="list">
              {shown.map(({ merchantId, merchantName, outlet }) => (
                <li key={outlet.id}>
                  <div className="grow stack">
                    <div>
                      <Link href={`/merchants/detail/?id=${merchantId}`} className="list-title">
                        {merchantName}
                      </Link>
                      <div className="list-sub">
                        {outlet.name} · dibuat {formatDateTime(outlet.createdAt)}
                      </div>
                    </div>
                    <Checklist state={outlet.onboarding} />
                  </div>
                  <OnboardingPill state={outlet.onboarding} />
                </li>
              ))}
            </ul>
          </section>
        </>
      )}
    </>
  );
}
