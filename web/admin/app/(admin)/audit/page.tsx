"use client";

import Link from "next/link";
import { useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { Empty, Loading, PageHeader } from "@tapumi-pos/ui";
import { formatDateTime } from "@tapumi-pos/ui/format";
import { api } from "@/lib/api";
import { auditText } from "@/lib/audit";
import { useLoad } from "@/lib/useLoad";

type Filter = { kind?: components["schemas"]["AdminAuditKind"]; adminId?: string; merchantId?: string };

function Entries({ filter }: { filter: Filter }) {
  const { data, setData, failed } = useLoad(() => api.GET("/v1/admin/audit", { params: { query: filter } }));
  const [error, setError] = useState(false);

  async function more() {
    if (!data?.nextCursor) return;
    const next = await api.GET("/v1/admin/audit", { params: { query: { ...filter, cursor: data.nextCursor } } }).catch(() => null);
    setError(!next?.data);
    if (next?.data) setData({ items: [...data.items, ...next.data.items], nextCursor: next.data.nextCursor });
  }

  if (failed) return <Empty>Catatan tidak bisa dimuat. Muat ulang halaman.</Empty>;
  if (!data) return <Loading>Memuat catatan…</Loading>;
  if (data.items.length === 0) return <Empty>Tidak ada perubahan yang cocok.</Empty>;
  return (
    <>
      <div className="table-wrap">
        <table>
          <thead>
            <tr>
              <th scope="col">Waktu</th>
              <th scope="col">Admin</th>
              <th scope="col">Perubahan</th>
              <th scope="col">Merchant</th>
            </tr>
          </thead>
          <tbody>
            {data.items.map((e) => (
              <tr key={e.id}>
                <td>{formatDateTime(e.createdAt)}</td>
                <td>{e.adminName || "Lewat server"}</td>
                <td>
                  {auditText(e)}
                  {e.detail && <div className="list-sub">{e.detail}</div>}
                  {e.reason && <div className="list-sub">Alasan: {e.reason}</div>}
                </td>
                <td>{e.merchantId ? <Link href={`/merchants/detail/?id=${e.merchantId}`}>{e.merchantName}</Link> : "–"}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {error && <p className="error">Belum bisa dimuat. Coba lagi.</p>}
      {data.nextCursor && (
        <div>
          <button type="button" className="btn" onClick={more}>
            Load more
          </button>
        </div>
      )}
    </>
  );
}

export default function AuditPage() {
  const admins = useLoad(() => api.GET("/v1/admin/admins")).data?.items ?? [];
  const merchants = useLoad(() => api.GET("/v1/admin/merchants")).data?.items ?? [];
  const [filter, setFilter] = useState<Filter>({});
  const pick = (key: keyof Filter) => (e: React.ChangeEvent<HTMLSelectElement>) => setFilter({ ...filter, [key]: e.target.value || undefined });

  return (
    <>
      <PageHeader title="Audit Log" sub="Setiap perubahan oleh admin tercatat di sini dan tidak bisa dihapus. Data pribadi owner tidak ikut dicatat." />
      <section className="card">
        <div className="filter-row">
          <select aria-label="Jenis perubahan" value={filter.kind ?? ""} onChange={pick("kind")}>
            <option value="">Semua perubahan</option>
            <option value="merchant">Merchant</option>
            <option value="owner">Owner</option>
            <option value="outlet">Outlet</option>
            <option value="admin">Admin</option>
          </select>
          <select aria-label="Merchant" value={filter.merchantId ?? ""} onChange={pick("merchantId")}>
            <option value="">Semua merchant</option>
            {merchants.map((m) => (
              <option key={m.id} value={m.id}>
                {m.name}
              </option>
            ))}
          </select>
          <select aria-label="Admin" value={filter.adminId ?? ""} onChange={pick("adminId")}>
            <option value="">Semua admin</option>
            {admins.map((a) => (
              <option key={a.id} value={a.id}>
                {a.name}
              </option>
            ))}
          </select>
        </div>
        <Entries key={JSON.stringify(filter)} filter={filter} />
      </section>
    </>
  );
}
