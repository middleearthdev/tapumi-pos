"use client";

import { useEffect, useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { Icon } from "@tapumi-pos/ui/Icon";
import { Badge, Empty, Kpi, Loading, PageHeader, Tabs } from "@tapumi-pos/ui";
import { api } from "@/lib/api";
import { downloadCsv, type Cell } from "@/lib/csv";
import { addDays, businessToday, formatDate, formatMonth } from "@/lib/dates";
import { formatDateTime, formatRupiah } from "@tapumi-pos/ui/format";
import { useOutletSelection, type Outlet } from "@/lib/outlets";

type S = components["schemas"];
type Totals = S["SalesTotals"];

const reports = [
  { id: "summary", label: "Summary" },
  { id: "items", label: "Sales by item" },
  { id: "payments", label: "Payment methods" },
  { id: "shifts", label: "Shifts" },
  { id: "voids-refunds", label: "Voids & refunds" },
  { id: "hourly", label: "Hourly" },
  { id: "tax", label: "Tax" },
] as const;
type ReportId = (typeof reports)[number]["id"];

const methodLabel: Record<string, string> = {
  cash: "Tunai",
  qris_static: "QRIS",
  card_debit: "Debit",
  card_credit: "Kredit",
  transfer: "Transfer",
};
const kindLabel: Record<S["VoidRefundKind"], string> = { void_order: "Void order", void_item: "Void item", refund: "Refund" };

interface Column<T> {
  head: string;
  // What the CSV gets: numbers without formatting.
  value: (row: T) => Cell;
  // What the table shows when it differs from the CSV.
  show?: (row: T) => React.ReactNode;
  num?: boolean;
}

function money<T>(head: string, value: (row: T) => number | undefined): Column<T> {
  return {
    head,
    value,
    num: true,
    show: (r) => {
      const v = value(r);
      return v === undefined ? "–" : formatRupiah(v);
    },
  };
}

function count<T>(head: string, value: (row: T) => number): Column<T> {
  return { head, value, num: true, show: (r) => value(r).toLocaleString("id-ID") };
}

function Table<T>({ columns, rows, file, empty, rowKey }: { columns: Column<T>[]; rows: T[]; file: string; empty: string; rowKey: (row: T) => string }) {
  if (rows.length === 0) return (
      <section className="card">
        <Empty mascot="boba">{empty}</Empty>
      </section>
    );
  return (
    <section className="card">
      <div className="card-head">
        <span className="muted small">{rows.length.toLocaleString("id-ID")} baris</span>
        <button
          type="button"
          className="btn btn-sm"
          onClick={() =>
            downloadCsv(
              file,
              columns.map((c) => c.head),
              rows.map((r) => columns.map((c) => c.value(r))),
            )
          }
        >
          <Icon name="download" size={16} /> Export CSV
        </button>
      </div>
      <div className="table-wrap" tabIndex={0}>
        <table>
          <thead>
            <tr>
              {columns.map((c) => (
                <th key={c.head} scope="col" className={c.num ? "num" : undefined}>
                  {c.head}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {rows.map((r) => (
              <tr key={rowKey(r)}>
                {columns.map((c) => (
                  <td key={c.head} className={c.num ? "num" : undefined}>
                    {c.show ? c.show(r) : c.value(r)}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}

function Change({ now, before }: { now: number; before: number }) {
  if (before === 0) return <small className="muted">Periode sebelumnya kosong</small>;
  const pct = Math.round(((now - before) / before) * 100);
  const tone = pct > 0 ? "green" : pct < 0 ? "red" : "grey";
  return (
    <small className="muted">
      <span className={`trend badge-${tone}`}>
        {pct > 0 ? "naik" : pct < 0 ? "turun" : "sama"}
        {pct !== 0 && ` ${Math.abs(pct)}%`}
      </span>{" "}
      dari periode sebelumnya
    </small>
  );
}

function SyncBanner({ issues }: { issues: S["DeviceSyncIssue"][] }) {
  if (issues.length === 0) return null;
  return (
    <section className="banner" role="status">
      <strong>Laporan ini mungkin belum lengkap</strong>
      <ul>
        {issues.map((d) => (
          <li key={d.deviceId}>
            {d.deviceName} ({d.deviceCode}, {d.outletName}):{" "}
            {[
              d.stale && (d.lastSyncAt ? `belum sinkron sejak ${formatDateTime(d.lastSyncAt)}` : "belum pernah sinkron"),
              d.rejected > 0 && `${d.rejected} transaksi ditolak server, cek Settings → Sync di tablet`,
            ]
              .filter(Boolean)
              .join("; ")}
            .
          </li>
        ))}
      </ul>
    </section>
  );
}

function SummaryView({ data, file }: { data: S["SalesSummary"]; file: string }) {
  const c = data.current;
  const rows: [string, number][] = [
    ["Penjualan kotor", c.gross],
    ["Diskon", -c.discounts],
    ["Penjualan bersih", c.subtotal],
    ["Service", c.service],
    ["Pajak", c.tax],
    ["Pembulatan tunai", c.rounding],
    ["Refund", -c.refundAmount],
  ];
  const t = (pick: (t: Totals) => number) => (d: S["DaySales"]) => pick(d.totals);
  return (
    <div className="stack">
      <SyncBanner issues={data.syncIssues} />
      <div className="grid-kpi">
        <Kpi icon="wallet" tone="purple" label="Diterima setelah refund" value={formatRupiah(c.received)}>
          <Change now={c.received} before={data.previous.received} />
        </Kpi>
        <Kpi icon="file" tone="blue" label="Transaksi" value={c.orders.toLocaleString("id-ID")}>
          <Change now={c.orders} before={data.previous.orders} />
        </Kpi>
        <Kpi icon="chart" tone="green" label="Rata-rata per transaksi" value={formatRupiah(c.average)}>
          <Change now={c.average} before={data.previous.average} />
        </Kpi>
        <Kpi icon="refresh" tone="orange" label="Void dan refund" value={`${c.voids} void, ${c.refunds} refund`} />
      </div>
      <section className="card">
        <table>
          <tbody>
            {rows.map(([label, value]) => (
              <tr key={label}>
                <th scope="row">{label}</th>
                <td className="num">{formatRupiah(value)}</td>
              </tr>
            ))}
            <tr className="total">
              <th scope="row">Diterima setelah refund</th>
              <td className="num">{formatRupiah(c.received)}</td>
            </tr>
          </tbody>
        </table>
        <p className="muted small">
          Bila harga menu sudah termasuk pajak, pajak adalah bagian dari penjualan bersih dan tidak ditambahkan lagi ke jumlah diterima. Refund dihitung pada hari
          uangnya dikembalikan.
        </p>
      </section>
      <Table<S["DaySales"]>
        file={file}
        empty="Belum ada penjualan di rentang ini."
        rows={data.days}
        rowKey={(d) => d.businessDate}
        columns={[
          { head: "Hari bisnis", value: (d) => d.businessDate, show: (d) => formatDate(d.businessDate) },
          count("Transaksi", t((x) => x.orders)),
          money("Kotor", t((x) => x.gross)),
          money("Diskon", t((x) => x.discounts)),
          money("Bersih", t((x) => x.subtotal)),
          money("Service", t((x) => x.service)),
          money("Pajak", t((x) => x.tax)),
          money("Pembulatan", t((x) => x.rounding)),
          money("Refund", t((x) => x.refundAmount)),
          money("Diterima", t((x) => x.received)),
          count("Void", t((x) => x.voids)),
        ]}
      />
    </div>
  );
}

function CategoryTotals({ items }: { items: S["ItemSales"][] }) {
  const sums = new Map<string, { quantity: number; net: number }>();
  for (const i of items) {
    const key = i.categoryName || "Lainnya";
    const s = sums.get(key) ?? { quantity: 0, net: 0 };
    sums.set(key, { quantity: s.quantity + i.quantity, net: s.net + i.net });
  }
  if (sums.size < 2) return null;
  return (
    <section className="card">
      <h2>Per kategori</h2>
      <table>
        <thead>
          <tr>
            <th scope="col">Kategori</th>
            <th scope="col" className="num">
              Jumlah
            </th>
            <th scope="col" className="num">
              Bersih
            </th>
          </tr>
        </thead>
        <tbody>
          {[...sums].sort((a, b) => b[1].net - a[1].net).map(([name, s]) => (
            <tr key={name}>
              <td>{name}</td>
              <td className="num">{s.quantity.toLocaleString("id-ID")}</td>
              <td className="num">{formatRupiah(s.net)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

type Loaded =
  | { id: "summary"; data: S["SalesSummary"] }
  | { id: "items"; data: S["ItemSalesReport"] }
  | { id: "payments"; data: S["PaymentTotalsReport"] }
  | { id: "shifts"; data: S["ShiftReport"] }
  | { id: "voids-refunds"; data: S["VoidsRefundsReport"] }
  | { id: "hourly"; data: S["HourlySalesReport"] }
  | { id: "tax"; data: S["TaxReport"] };

async function load(id: ReportId, query: { from: string; to: string; outletId?: string }): Promise<Loaded | null> {
  const params = { params: { query } };
  switch (id) {
    case "summary": {
      const { data } = await api.GET("/v1/backoffice/reports/summary", params);
      return data ? { id, data } : null;
    }
    case "items": {
      const { data } = await api.GET("/v1/backoffice/reports/items", params);
      return data ? { id, data } : null;
    }
    case "payments": {
      const { data } = await api.GET("/v1/backoffice/reports/payments", params);
      return data ? { id, data } : null;
    }
    case "shifts": {
      const { data } = await api.GET("/v1/backoffice/reports/shifts", params);
      return data ? { id, data } : null;
    }
    case "voids-refunds": {
      const { data } = await api.GET("/v1/backoffice/reports/voids-refunds", params);
      return data ? { id, data } : null;
    }
    case "hourly": {
      const { data } = await api.GET("/v1/backoffice/reports/hourly", params);
      return data ? { id, data } : null;
    }
    case "tax": {
      const { data } = await api.GET("/v1/backoffice/reports/tax", params);
      return data ? { id, data } : null;
    }
  }
}

function View({ report, file, zoneOf }: { report: Loaded; file: string; zoneOf: (outletName: string) => string | undefined }) {
  const hour = (h: number) => `${String(h).padStart(2, "0")}.00–${String(h).padStart(2, "0")}.59`;
  switch (report.id) {
    case "summary":
      return <SummaryView data={report.data} file={file} />;
    case "items":
      return (
        <div className="stack">
          <CategoryTotals items={report.data.items} />
          <Table<S["ItemSales"]>
            file={file}
            empty="Belum ada item terjual di rentang ini."
            rows={report.data.items}
            rowKey={(r) => r.itemId + r.variantId}
            columns={[
              { head: "Item", value: (r) => r.itemName },
              { head: "Varian", value: (r) => r.variantName },
              { head: "Kategori", value: (r) => r.categoryName },
              count("Jumlah", (r) => r.quantity),
              money("Kotor", (r) => r.gross),
              money("Bersih", (r) => r.net),
            ]}
          />
          <p className="muted small">Refund tidak mengurangi angka di sini. Lihat Voids &amp; refunds.</p>
        </div>
      );
    case "payments":
      return (
        <div className="stack">
          <Table<S["PaymentTotal"]>
            file={file}
            empty="Belum ada pembayaran di rentang ini."
            rows={report.data.items}
            rowKey={(r) => r.method}
            columns={[
              { head: "Metode", value: (r) => methodLabel[r.method] ?? r.method },
              count("Pembayaran", (r) => r.payments),
              money("Diterima", (r) => r.amount),
              count("Refund", (r) => r.refunds),
              money("Nilai refund", (r) => r.refundAmount),
              money("Setelah refund", (r) => r.amount - r.refundAmount),
            ]}
          />
          <p className="note">
            Selisih kas dari shift yang sudah ditutup, termasuk koreksi: <strong>{formatRupiah(report.data.cashDifference)}</strong>
          </p>
        </div>
      );
    case "shifts":
      return (
        <Table<S["ShiftRow"]>
          file={file}
          empty="Belum ada shift di rentang ini."
          rows={report.data.items}
          rowKey={(r) => r.id}
          columns={[
            { head: "Hari bisnis", value: (r) => r.businessDate, show: (r) => formatDate(r.businessDate) },
            { head: "Outlet", value: (r) => r.outletName },
            { head: "Perangkat", value: (r) => r.deviceCode },
            { head: "Dibuka", value: (r) => r.openedAt, show: (r) => formatDateTime(r.openedAt, zoneOf(r.outletName)) },
            { head: "Dibuka oleh", value: (r) => r.openedBy },
            {
              head: "Ditutup",
              value: (r) => r.closedAt,
              show: (r) => (r.closedAt ? formatDateTime(r.closedAt, zoneOf(r.outletName)) : <Badge tone="orange">Masih terbuka</Badge>),
            },
            { head: "Ditutup oleh", value: (r) => r.closedBy },
            money("Modal awal", (r) => r.openingCash),
            money("Seharusnya", (r) => r.expectedCash),
            money("Dihitung", (r) => r.countedCash),
            money("Selisih", (r) => r.difference),
            { head: "Catatan", value: (r) => r.note },
            money("Koreksi", (r) => r.adjustment),
            money("Selisih akhir", (r) => (r.difference === undefined ? undefined : r.difference + r.adjustment)),
            { head: "Alasan koreksi", value: (r) => r.adjustmentNote },
          ]}
        />
      );
    case "voids-refunds":
      return (
        <Table<S["VoidRefundRow"]>
          file={file}
          empty="Tidak ada void atau refund di rentang ini."
          rows={report.data.items}
          rowKey={(r) => r.id}
          columns={[
            { head: "Waktu", value: (r) => r.occurredAt, show: (r) => formatDateTime(r.occurredAt, zoneOf(r.outletName)) },
            { head: "Jenis", value: (r) => kindLabel[r.kind] },
            { head: "Outlet", value: (r) => r.outletName },
            { head: "No. struk", value: (r) => r.receiptNo },
            money("Nilai", (r) => r.amount),
            { head: "Metode", value: (r) => (r.method ? (methodLabel[r.method] ?? r.method) : "") },
            { head: "Alasan", value: (r) => r.reason },
            { head: "Staf", value: (r) => r.staff },
            { head: "Disetujui", value: (r) => r.approvedBy },
          ]}
        />
      );
    case "hourly":
      return (
        <Table<S["HourSales"]>
          file={file}
          empty="Belum ada penjualan di rentang ini."
          rows={report.data.items}
          rowKey={(r) => String(r.hour)}
          columns={[
            { head: "Jam outlet", value: (r) => hour(r.hour) },
            count("Transaksi", (r) => r.orders),
            money("Total", (r) => r.total),
          ]}
        />
      );
    case "tax":
      return (
        <div className="stack">
          <Table<S["TaxMonth"]>
            file={file}
            empty="Belum ada penjualan di rentang ini."
            rows={report.data.items}
            rowKey={(r) => r.month + r.outletId}
            columns={[
              { head: "Bulan", value: (r) => r.month, show: (r) => formatMonth(r.month) },
              { head: "Outlet", value: (r) => r.outletName },
              money("Dasar pengenaan", (r) => r.taxBase),
              money("Pajak", (r) => r.tax),
              money("Refund", (r) => r.refundAmount),
            ]}
          />
          <p className="muted small">
            Hanya hari di rentang yang kamu pilih. Refund ditampilkan terpisah dan belum mengurangi pajak; tanyakan ke konsultan pajak kamu cara melaporkannya.
          </p>
        </div>
      );
  }
}

const presets = [
  { label: "Hari ini", from: 0, to: 0 },
  { label: "Kemarin", from: -1, to: -1 },
  { label: "7 hari", from: -6, to: 0 },
  { label: "30 hari", from: -29, to: 0 },
];

function ReportsFor({ outlets }: { outlets: Outlet[] }) {
  const today = businessToday(outlets[0]);
  const [id, setId] = useState<ReportId>("summary");
  const [outletId, setOutletId] = useState("");
  const [from, setFrom] = useState(today);
  const [to, setTo] = useState(today);
  const [result, setResult] = useState<{ key: string; report: Loaded | null } | null>(null);

  const invalid = !from || !to || to < from;
  const key = [id, outletId, from, to].join("|");
  useEffect(() => {
    if (invalid) return;
    let active = true;
    load(id, { from, to, ...(outletId && { outletId }) })
      .catch(() => null)
      .then((report) => active && setResult({ key, report }));
    return () => {
      active = false;
    };
  }, [id, outletId, from, to, key, invalid]);

  const zoneOf = (name: string) => outlets.find((o) => o.name === name)?.timezone;
  const monthStart = `${today.slice(0, 8)}01`;
  const ranges = [
    ...presets.map((p) => ({ label: p.label, from: addDays(today, p.from), to: addDays(today, p.to) })),
    { label: "Bulan ini", from: monthStart, to: today },
    { label: "Bulan lalu", from: `${addDays(monthStart, -1).slice(0, 8)}01`, to: addDays(monthStart, -1) },
  ];
  const pick = (f: string, t: string) => {
    setFrom(f);
    setTo(t);
  };

  return (
    <div className="stack">
      <PageHeader title="Reports" sub="Dihitung per hari bisnis outlet, bukan per tengah malam." />
      <section className="card filters">
        {outlets.length > 1 && (
          <label className="field">
            <span>Outlet</span>
            <select value={outletId} onChange={(e) => setOutletId(e.target.value)}>
              <option value="">Semua outlet</option>
              {outlets.map((o) => (
                <option key={o.id} value={o.id}>
                  {o.name}
                </option>
              ))}
            </select>
          </label>
        )}
        <label className="field">
          <span>Dari</span>
          <input type="date" value={from} max={to || undefined} onChange={(e) => setFrom(e.target.value)} />
        </label>
        <label className="field">
          <span>Sampai</span>
          <input type="date" value={to} min={from || undefined} onChange={(e) => setTo(e.target.value)} />
        </label>
        <div className="segmented">
          {ranges.map((r) => (
            <button key={r.label} type="button" aria-pressed={from === r.from && to === r.to} onClick={() => pick(r.from, r.to)}>
              {r.label}
            </button>
          ))}
        </div>
      </section>
      <Tabs label="Jenis laporan" tabs={reports} value={id} onChange={setId} />
      {invalid ? (
        <p className="error">Pilih tanggal awal dan akhir. Tanggal akhir tidak boleh sebelum tanggal awal.</p>
      ) : result?.key !== key ? (
        <Loading>Memuat laporan…</Loading>
      ) : result.report ? (
        <View report={result.report} file={`${id}_${from}_${to}.csv`} zoneOf={zoneOf} />
      ) : (
        <p className="error">Laporan belum bisa dimuat. Rentang maksimal 366 hari; coba lagi sebentar lagi.</p>
      )}
    </div>
  );
}

function Reports() {
  const { outlets } = useOutletSelection();
  if (outlets.length === 0) return <Empty mascot="laptop">Belum ada outlet.</Empty>;
  return <ReportsFor outlets={outlets} />;
}

export default function ReportsPage() {
  return <Reports />;
}
