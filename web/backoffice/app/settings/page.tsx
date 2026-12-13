"use client";

import { Suspense, useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import type { components } from "@tapumi-pos/api-client";
import { AppShell } from "@/components/AppShell";
import { api } from "@/lib/api";
import { webClient } from "@/lib/session";
import { parseFieldErrors, parseRupiah } from "@/lib/format";

type Outlet = components["schemas"]["OutletSettings"];
type Input = components["schemas"]["OutletSettingsInput"];

const timezones: { value: Input["timezone"]; label: string }[] = [
  { value: "Asia/Jakarta", label: "WIB (Asia/Jakarta)" },
  { value: "Asia/Makassar", label: "WITA (Asia/Makassar)" },
  { value: "Asia/Jayapura", label: "WIT (Asia/Jayapura)" },
];

// Percent text ("10" or "2,5") ↔ basis points; money and rates never pass through floats on the server.
function toBp(v: string): number {
  const [whole, frac = ""] = v.trim().replace(",", ".").split(".");
  return Number(whole || "0") * 100 + Number((frac + "00").slice(0, 2));
}
function fromBp(bp: number): string {
  return bp % 100 === 0 ? String(bp / 100) : `${Math.floor(bp / 100)},${String(bp % 100).padStart(2, "0").replace(/0$/, "")}`;
}

const orderTypes: { value: Input["orderTypes"][number]; label: string }[] = [
  { value: "dine_in", label: "Makan di tempat" },
  { value: "take_away", label: "Bawa pulang" },
];
const methods: { value: Input["paymentMethods"][number]; label: string }[] = [
  { value: "cash", label: "Tunai" },
  { value: "qris_static", label: "QRIS" },
  { value: "card_debit", label: "Debit" },
  { value: "card_credit", label: "Kredit" },
  { value: "transfer", label: "Transfer" },
];

// Toggles a value in a list while keeping the given display order.
function toggle<T>(list: T[], value: T, order: T[]): T[] {
  const next = list.includes(value) ? list.filter((v) => v !== value) : [...list, value];
  return order.filter((v) => next.includes(v));
}

function toInput(o: Outlet): Input {
  const rest: Partial<Outlet> = { ...o };
  delete rest.id;
  delete rest.edition;
  return rest as Input;
}

function Field({ label, error, help, children }: { label: string; error?: string; help?: string; children: React.ReactNode }) {
  return (
    <label className="field">
      <span>{label}</span>
      {children}
      {help && !error && <small className="muted">{help}</small>}
      {error && <small className="error">{error}</small>}
    </label>
  );
}

// Checkbox groups need a fieldset: a wrapping label would make its caption toggle the first box.
function Group({ label, error, help, children }: { label: string; error?: string; help?: string; children: React.ReactNode }) {
  return (
    <fieldset className="field">
      <legend>{label}</legend>
      {children}
      {help && !error && <small className="muted">{help}</small>}
      {error && <small className="error">{error}</small>}
    </fieldset>
  );
}

function PercentInput({ bp, onChange, id }: { bp: number; onChange: (bp: number) => void; id?: string }) {
  const [text, setText] = useState(fromBp(bp));
  return (
    <span className="suffix">
      <input
        id={id}
        inputMode="decimal"
        value={text}
        onChange={(e) => {
          const v = e.target.value;
          if (!/^\d{0,3}([.,]\d{0,2})?$/.test(v)) return;
          setText(v);
          onChange(toBp(v));
        }}
      />
      <span>%</span>
    </span>
  );
}

function SettingsForm({ outlet, onSaved }: { outlet: Outlet; onSaved: (o: Outlet) => void }) {
  const [form, setForm] = useState<Input>(toInput(outlet));
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [status, setStatus] = useState<"" | "saving" | "saved" | "failed">("");
  const set = <K extends keyof Input>(k: K, v: Input[K]) => {
    setForm((f) => ({ ...f, [k]: v }));
    setStatus("");
  };

  async function save(e: React.FormEvent) {
    e.preventDefault();
    setStatus("saving");
    setErrors({});
    const { data, error } = await api.PUT("/v1/backoffice/outlets/{outletId}", {
      params: { path: { outletId: outlet.id }, header: webClient },
      body: form,
    });
    if (data) {
      setForm(toInput(data));
      onSaved(data);
      setStatus("saved");
      return;
    }
    setErrors(error?.code === "validation_failed" ? parseFieldErrors(error.detail) : {});
    setStatus("failed");
  }

  return (
    <form onSubmit={save} className="settings">
      <section>
        <h2>Outlet</h2>
        <Field label="Outlet name" error={errors.name}>
          <input value={form.name} maxLength={100} onChange={(e) => set("name", e.target.value)} required />
        </Field>
        <Field label="Address" error={errors.address} help="Dicetak di struk.">
          <textarea value={form.address} maxLength={300} rows={2} onChange={(e) => set("address", e.target.value)} />
        </Field>
        <div className="row">
          <Field label="Time zone" error={errors.timezone}>
            <select value={form.timezone} onChange={(e) => set("timezone", e.target.value as Input["timezone"])}>
              {timezones.map((t) => (
                <option key={t.value} value={t.value}>
                  {t.label}
                </option>
              ))}
            </select>
          </Field>
          <Field
            label="Business day starts at"
            error={errors.businessDayStartsAt}
            help="Penjualan sebelum jam ini masuk ke hari sebelumnya."
          >
            <input type="time" value={form.businessDayStartsAt} onChange={(e) => set("businessDayStartsAt", e.target.value)} required />
          </Field>
        </div>
      </section>

      <section>
        <h2>Tax & service</h2>
        <div className="row">
          <Field label="Tax label" error={errors.taxLabel} help="Mis. PBJT atau PB1. Dicetak di struk.">
            <input value={form.taxLabel} maxLength={20} onChange={(e) => set("taxLabel", e.target.value)} required />
          </Field>
          <Field label="Tax rate" error={errors.taxRateBp} help="Maksimal 10% (PBJT).">
            <PercentInput bp={form.taxRateBp} onChange={(v) => set("taxRateBp", v)} />
          </Field>
        </div>
        <label className="check">
          <input type="checkbox" checked={form.taxInclusive} onChange={(e) => set("taxInclusive", e.target.checked)} />
          Harga menu sudah termasuk pajak
        </label>
        <div className="row">
          <Field label="Service charge" error={errors.serviceRateBp} help="Isi 0 bila tidak memakai service charge.">
            <PercentInput bp={form.serviceRateBp} onChange={(v) => set("serviceRateBp", v)} />
          </Field>
          <Field label="Tax number" error={errors.taxNumber} help="NPWPD, opsional. Dicetak di struk.">
            <input value={form.taxNumber} maxLength={40} onChange={(e) => set("taxNumber", e.target.value)} />
          </Field>
        </div>
        <label className="check">
          <input type="checkbox" checked={form.serviceTaxable} onChange={(e) => set("serviceTaxable", e.target.checked)} />
          Service charge ikut dikenai pajak
        </label>
        <p className="muted small">Aturan pajak bisa berbeda per daerah. Cek perda kota kamu atau tanyakan ke konsultan pajak.</p>
      </section>

      <section>
        <h2>Register</h2>
        <div className="row">
          <Field
            label="Counter preset"
            error={errors.counterPreset}
            help={
              form.counterPreset === "kitchen"
                ? "Nomor antrean, daftar Diproses dan Siap untuk memanggil pelanggan."
                : "Tanpa antrean. Setelah bayar langsung kembali ke pesanan baru."
            }
          >
            <select value={form.counterPreset} onChange={(e) => set("counterPreset", e.target.value as Input["counterPreset"])}>
              <option value="kitchen">Dengan dapur</option>
              <option value="quick">Cepat</option>
            </select>
          </Field>
          <Field label="Order name" error={errors.orderName} help="Nama pelanggan atau nomor meja di pesanan.">
            <select value={form.orderName} onChange={(e) => set("orderName", e.target.value as Input["orderName"])}>
              <option value="off">Tidak dipakai</option>
              <option value="optional">Opsional</option>
              <option value="required">Wajib</option>
            </select>
          </Field>
        </div>
        <Group label="Order types" error={errors.orderTypes} help="Kasir hanya ditanya tipe pesanan bila lebih dari satu aktif.">
          <span className="checks">
            {orderTypes.map((t) => (
              <label key={t.value} className="check">
                <input
                  type="checkbox"
                  checked={form.orderTypes.includes(t.value)}
                  onChange={() => set("orderTypes", toggle(form.orderTypes, t.value, orderTypes.map((x) => x.value)))}
                />
                {t.label}
              </label>
            ))}
          </span>
        </Group>
        <Group label="Payment methods" error={errors.paymentMethods} help="QRIS statis, Debit, Kredit, dan Transfer hanya dicatat, tanpa koneksi ke bank.">
          <span className="checks">
            {methods.map((m) => (
              <label key={m.value} className="check">
                <input
                  type="checkbox"
                  checked={form.paymentMethods.includes(m.value)}
                  onChange={() => set("paymentMethods", toggle(form.paymentMethods, m.value, methods.map((x) => x.value)))}
                />
                {m.label}
              </label>
            ))}
          </span>
        </Group>
        <Field label="Lock after idle" error={errors.idleLockMinutes} help="Tablet terkunci dan staf masuk lagi dengan PIN.">
          <span className="suffix">
            <input
              type="number"
              min={1}
              max={60}
              value={form.idleLockMinutes}
              onChange={(e) => set("idleLockMinutes", Number(e.target.value))}
            />
            <span>menit</span>
          </span>
        </Field>
      </section>

      <section>
        <h2>Cash & discounts</h2>
        <div className="row">
          <Field label="Cash rounding" error={errors.cashRoundingMode ?? errors.cashRoundingUnit} help="Hanya untuk pembayaran tunai.">
            <select
              value={form.cashRoundingMode === "none" ? "none" : `${form.cashRoundingMode}:${form.cashRoundingUnit}`}
              onChange={(e) => {
                const [mode, unit] = e.target.value.split(":");
                setForm((f) => ({
                  ...f,
                  cashRoundingMode: mode as Input["cashRoundingMode"],
                  cashRoundingUnit: Number(unit ?? 0) as Input["cashRoundingUnit"],
                }));
                setStatus("");
              }}
            >
              <option value="none">Tanpa pembulatan</option>
              {(["nearest", "down"] as const).flatMap((m) =>
                ([100, 500, 1000] as const).map((u) => (
                  <option key={`${m}:${u}`} value={`${m}:${u}`}>
                    {m === "nearest" ? "Terdekat" : "Ke bawah"} Rp{u.toLocaleString("id-ID")}
                  </option>
                )),
              )}
            </select>
          </Field>
          <Field
            label="Manual discount without PIN"
            error={errors.manualDiscountLimitBp}
            help="Diskon manual di atas batas ini butuh PIN manajer. 0 = selalu butuh PIN."
          >
            <PercentInput bp={form.manualDiscountLimitBp} onChange={(v) => set("manualDiscountLimitBp", v)} />
          </Field>
        </div>
        <Field label="Cash out without PIN" error={errors.cashOutLimit} help="Kas keluar di atas jumlah ini butuh PIN manajer.">
          <span className="suffix">
            <span>Rp</span>
            <input
              inputMode="numeric"
              value={form.cashOutLimit === 0 ? "" : form.cashOutLimit.toLocaleString("id-ID")}
              placeholder="0"
              onChange={(e) => set("cashOutLimit", parseRupiah(e.target.value))}
            />
          </span>
        </Field>
        <label className="check">
          <input type="checkbox" checked={form.blindClose} onChange={(e) => set("blindClose", e.target.checked)} />
          Kasir menghitung laci tanpa melihat kas seharusnya saat tutup shift
        </label>
      </section>

      <section>
        <h2>Receipt</h2>
        <Field label="Receipt header" error={errors.receiptHeader} help="Teks di atas struk, mis. nomor WhatsApp outlet.">
          <textarea value={form.receiptHeader} maxLength={500} rows={2} onChange={(e) => set("receiptHeader", e.target.value)} />
        </Field>
        <Field label="Receipt footer" error={errors.receiptFooter} help="Teks di bawah struk, mis. ucapan terima kasih.">
          <textarea value={form.receiptFooter} maxLength={500} rows={2} onChange={(e) => set("receiptFooter", e.target.value)} />
        </Field>
      </section>

      <div className="actions">
        <button type="submit" disabled={status === "saving"}>
          {status === "saving" ? "Saving…" : "Save changes"}
        </button>
        <span role="status" className={status === "failed" ? "error" : "muted"}>
          {status === "saved" && "Tersimpan. Tablet kasir memakai pengaturan baru saat sinkron berikutnya."}
          {status === "failed" && "Belum tersimpan. Periksa isian yang ditandai."}
        </span>
      </div>
    </form>
  );
}

function Settings() {
  const router = useRouter();
  const selected = useSearchParams().get("outlet");
  const [outlets, setOutlets] = useState<Outlet[] | null>(null);

  useEffect(() => {
    api.GET("/v1/backoffice/outlets").then(({ data }) => setOutlets(data?.items ?? []));
  }, []);

  if (outlets === null) return <p className="muted">Memuat outlet…</p>;
  if (outlets.length === 0) return <p className="muted">Belum ada outlet.</p>;
  const outlet = outlets.find((o) => o.id === selected) ?? outlets[0];

  return (
    <>
      <h1>Settings</h1>
      {outlets.length > 1 && (
        <label className="field narrow">
          <span>Outlet</span>
          <select value={outlet.id} onChange={(e) => router.replace(`/settings/?outlet=${e.target.value}`)}>
            {outlets.map((o) => (
              <option key={o.id} value={o.id}>
                {o.name}
              </option>
            ))}
          </select>
        </label>
      )}
      <SettingsForm
        key={outlet.id}
        outlet={outlet}
        onSaved={(o) => setOutlets((list) => list?.map((x) => (x.id === o.id ? o : x)) ?? null)}
      />
    </>
  );
}

export default function SettingsPage() {
  return (
    <AppShell>
      <Suspense>
        <Settings />
      </Suspense>
    </AppShell>
  );
}
