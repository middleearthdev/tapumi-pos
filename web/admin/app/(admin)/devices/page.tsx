"use client";

import Link from "next/link";
import { useState } from "react";
import { Empty, Loading, PageHeader, Tabs } from "@tapumi-pos/ui";
import { formatDateTime } from "@tapumi-pos/ui/format";
import { deviceHasIssue, DeviceStatus } from "@/components/DeviceStatus";
import { api } from "@/lib/api";
import { useLoad } from "@/lib/useLoad";

export default function DevicesPage() {
  const { data, failed } = useLoad(() => api.GET("/v1/admin/devices"));
  const [view, setView] = useState<"issues" | "all">("issues");
  const all = data?.items ?? [];
  const issues = all.filter(deviceHasIssue);
  const shown = view === "issues" ? issues : all;

  return (
    <>
      <PageHeader title="Device Health" sub="Tablet yang lebih dari 24 jam tidak sinkron, atau transaksinya ditolak server." />
      {failed ? (
        <Empty>Tablet tidak bisa dimuat. Muat ulang halaman.</Empty>
      ) : !data ? (
        <Loading>Memuat tablet…</Loading>
      ) : (
        <>
          <Tabs
            label="Tablet"
            value={view}
            onChange={setView}
            tabs={[
              { id: "issues", label: `Needs attention (${issues.length})` },
              { id: "all", label: `All (${all.length})` },
            ]}
          />
          <section className="card">
            {shown.length === 0 ? (
              <Empty>{view === "issues" ? "Semua tablet sehat." : "Belum ada tablet yang terpasang."}</Empty>
            ) : (
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th scope="col">Tablet</th>
                      <th scope="col">Merchant</th>
                      <th scope="col">Sinkron terakhir</th>
                      <th scope="col">Versi</th>
                      <th scope="col">Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    {shown.map((d) => (
                      <tr key={d.id}>
                        <td>
                          {d.name}
                          <div className="list-sub">{d.deviceCode}</div>
                        </td>
                        <td>
                          <Link href={`/merchants/detail/?id=${d.merchantId}`}>{d.merchantName}</Link>
                          <div className="list-sub">{d.outletName}</div>
                        </td>
                        <td>{formatDateTime(d.lastSyncAt)}</td>
                        <td>{d.appVersion ?? "–"}</td>
                        <td>
                          <DeviceStatus device={d} />
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </>
      )}
    </>
  );
}
