"use client";

import Link from "next/link";
import type { components } from "@tapumi-pos/api-client";
import { Empty, Kpi, Loading, PageHeader } from "@tapumi-pos/ui";
import { formatDateTime } from "@tapumi-pos/ui/format";
import { api } from "@/lib/api";
import { auditText } from "@/lib/audit";
import { useSession } from "@/lib/session";
import { useLoad } from "@/lib/useLoad";

type Attention = components["schemas"]["AdminAttention"];

const attentionRows = 8;
const kinds: Record<Attention["kind"], { label: string; tone: string }> = {
  device_rejected: { label: "Transaksi ditolak", tone: "badge-red" },
  device_stale: { label: "Tidak sinkron", tone: "badge-orange" },
  onboarding_stuck: { label: "Onboarding macet", tone: "badge-orange" },
  no_sales: { label: "Sepi", tone: "badge-grey" },
};

function detail(a: Attention): string {
  switch (a.kind) {
    case "device_rejected":
      return `${a.deviceName}: ${a.count} transaksi ditolak server`;
    case "device_stale":
      return a.lastSyncAt ? `${a.deviceName}: sinkron terakhir ${formatDateTime(a.lastSyncAt)}` : `${a.deviceName}: belum pernah sinkron`;
    case "onboarding_stuck":
      return "Belum lengkap lebih dari 7 hari";
    case "no_sales":
      return `Penjualan terakhir ${new Date(`${a.lastSaleDate}T00:00:00`).toLocaleDateString("id-ID", { dateStyle: "medium" })}`;
  }
}

const services = { database: "Database", redis: "Redis", worker: "Worker (laporan)" };

export default function DashboardPage() {
  const admin = useSession();
  const { data: d, failed } = useLoad(() => api.GET("/v1/admin/dashboard"));

  return (
    <>
      <PageHeader title="Dashboard" sub={`Halo, ${admin.name}. Ini yang perlu dicek hari ini.`} />
      {failed ? (
        <Empty>Dashboard tidak bisa dimuat. Muat ulang halaman.</Empty>
      ) : !d ? (
        <Loading>Memuat dashboard…</Loading>
      ) : (
        <>
          <div className="grid-kpi">
            <Kpi icon="store" tone="purple" label="Merchant aktif" value={String(d.merchants)} />
            <Kpi icon="home" tone="blue" label="Outlet" value={String(d.outlets)} />
            <Kpi icon="device" tone="green" label="Tablet terpasang" value={String(d.devices)} />
            <Kpi icon="clock" tone="orange" label="Outlet masih onboarding" value={String(d.onboarding)} />
          </div>
          <section className="card">
            <div className="card-head">
              <h2>Perlu perhatian</h2>
            </div>
            {d.attention.length === 0 && <Empty mascot="wave">Tidak ada yang perlu ditindaklanjuti.</Empty>}
            <ul className="list">
              {d.attention.slice(0, attentionRows).map((a, i) => (
                <li key={i}>
                  <div className="grow">
                    <Link href={`/merchants/detail/?id=${a.merchantId}`} className="list-title">
                      {a.merchantName}
                    </Link>
                    <div className="list-sub">
                      {a.outletName} · {detail(a)}
                    </div>
                  </div>
                  <span className={`pill ${kinds[a.kind].tone}`}>{kinds[a.kind].label}</span>
                </li>
              ))}
            </ul>
            {d.attention.length > attentionRows && (
              <p className="muted small">
                Dan {d.attention.length - attentionRows} lainnya. Lihat <Link href="/devices">Device Health</Link> dan <Link href="/onboarding">Onboarding</Link>.
              </p>
            )}
          </section>
          <div className="till-layout">
            <section className="card">
              <div className="card-head">
                <h2>Aktivitas admin</h2>
                <Link href="/audit">Audit Log</Link>
              </div>
              {d.activity.length === 0 && <p className="muted">Belum ada aktivitas.</p>}
              <ul className="list">
                {d.activity.map((e) => (
                  <li key={e.id}>
                    <div className="grow">
                      <div className="list-title">{e.adminName || "Lewat server"}</div>
                      <div className="list-sub">{[auditText(e), e.merchantName, formatDateTime(e.createdAt)].filter(Boolean).join(" · ")}</div>
                    </div>
                  </li>
                ))}
              </ul>
            </section>
            <section className="card">
              <div className="card-head">
                <h2>Kesehatan sistem</h2>
              </div>
              <ul className="list">
                {d.health.map((h) => (
                  <li key={h.name}>
                    <span className="grow">{services[h.name]}</span>
                    <span className={`pill ${h.ok ? "badge-green" : "badge-red"}`}>{h.ok ? "Normal" : "Perlu dicek"}</span>
                  </li>
                ))}
              </ul>
            </section>
          </div>
        </>
      )}
    </>
  );
}
