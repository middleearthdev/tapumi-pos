"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { Badge, Empty, Loading, PageHeader } from "@tapumi-pos/ui";
import { formatDateTime } from "@tapumi-pos/ui/format";
import { Icon } from "@tapumi-pos/ui/Icon";
import { Checklist, OnboardingPill } from "@/components/Checklist";
import { DeviceStatus } from "@/components/DeviceStatus";
import { InviteDialog } from "@/components/InviteDialog";
import { FormDialog, reasonField, zoneShort, type Zone } from "@/components/form";
import { api, header, saveErrors } from "@/lib/api";
import { useLoad } from "@/lib/useLoad";

type Merchant = components["schemas"]["AdminMerchant"];
type Open = "rename" | "owner" | "outlet" | "active" | "invite" | null;

const editions = { counter: "Counter", table: "Table", bakery: "Bakery" };

function Detail({ id, invite }: { id: string; invite: boolean }) {
  const router = useRouter();
  const params = { path: { merchantId: id } };
  const write = { ...params, ...header };
  const { data: m, setData, failed } = useLoad<Merchant>(() => api.GET("/v1/admin/merchants/{merchantId}", { params }));
  const [open, setOpen] = useState<Open>(invite ? "invite" : null);
  const close = () => {
    setOpen(null);
    // a reload must not open the invitation again
    if (invite) router.replace(`/merchants/detail/?id=${id}`);
  };

  if (failed) return <Empty>Merchant tidak ditemukan atau server tidak bisa dihubungi.</Empty>;
  if (!m) return <Loading>Memuat merchant…</Loading>;

  // Shows the saved merchant and closes the dialog, or returns the field errors.
  const saved = (r: { data?: Merchant; error?: { code?: string; detail?: string } }, field?: string) => {
    if (!r.data) return saveErrors(r.error, field);
    setData(r.data);
    close();
    return null;
  };
  const update = (body: { name: string; active: boolean; reason?: string }) => api.PUT("/v1/admin/merchants/{merchantId}", { params: write, body });

  return (
    <>
      <PageHeader
        title={m.name}
        sub={`Terdaftar ${formatDateTime(m.createdAt)}`}
        actions={
          <>
            <span className={`pill ${m.active ? "badge-green" : "badge-grey"}`}>{m.active ? "Aktif" : "Nonaktif"}</span>
            <button type="button" className="btn" onClick={() => setOpen("rename")}>
              Rename
            </button>
            <button type="button" className={m.active ? "btn btn-quiet-danger" : "btn btn-primary"} onClick={() => setOpen("active")}>
              {m.active ? "Deactivate" : "Activate"}
            </button>
          </>
        }
      />
      {open === "rename" && (
        <FormDialog
          title="Rename merchant"
          fields={[{ name: "name", label: "Business name", max: 100, value: m.name }]}
          onClose={close}
          onSave={async (v) => saved(await update({ name: v.name, active: m.active }))}
        />
      )}
      {open === "owner" && (
        <FormDialog
          title="Change owner"
          note="Kalau email diganti, owner lama langsung keluar dari backoffice dan hanya email baru yang bisa masuk."
          fields={[
            { name: "name", label: "Owner name", max: 60, value: m.owner.name },
            { name: "email", label: "Owner Google email", type: "email", value: m.owner.email },
            { name: "phone", label: "Owner WhatsApp", type: "tel", value: m.owner.phone, optional: true },
            { ...reasonField, when: (v) => v.email.trim().toLowerCase() !== m.owner.email },
          ]}
          onClose={close}
          onSave={async (v) => saved(await api.PUT("/v1/admin/merchants/{merchantId}/owner", { params: write, body: { name: v.name, email: v.email, phone: v.phone, reason: v.reason } }), "email")}
        />
      )}
      {open === "outlet" && (
        <FormDialog
          title="Add outlet"
          note="Outlet baru memakai edisi Counter. Alamat, pajak, dan struk diisi owner di backoffice."
          save="Add outlet"
          fields={[
            { name: "name", label: "Outlet name", max: 100 },
            { name: "timezone", label: "Time zone", type: "timezone" },
          ]}
          onClose={close}
          onSave={async (v) =>
            saved(await api.POST("/v1/admin/merchants/{merchantId}/outlets", { params: write, body: { name: v.name, timezone: v.timezone as Zone } }))
          }
        />
      )}
      {open === "active" && (
        <FormDialog
          title={m.active ? `Deactivate ${m.name}?` : `Activate ${m.name}?`}
          note={
            m.active
              ? "Owner langsung keluar dan tidak bisa membuka backoffice. Tablet yang sudah terpasang tetap bisa berjualan dan mengirim transaksi, supaya tidak ada penjualan yang hilang."
              : "Owner bisa masuk ke backoffice lagi. Semua data masih ada."
          }
          save={m.active ? "Yes, deactivate" : "Yes, activate"}
          danger={m.active}
          fields={m.active ? [reasonField] : []}
          onClose={close}
          onSave={async (v) => saved(await update({ name: m.name, active: !m.active, reason: v.reason }))}
        />
      )}
      {open === "invite" && <InviteDialog merchant={m} onClose={close} />}
      <section className="card">
        <div className="card-head">
          <h2>Owner</h2>
          <div className="actions">
            {!m.owner.signedIn && (
              <button type="button" className="btn" onClick={() => setOpen("invite")}>
                Invitation
              </button>
            )}
            <button type="button" className="btn" onClick={() => setOpen("owner")}>
              Change owner
            </button>
          </div>
        </div>
        <ul className="list">
          <li>
            <div className="grow">
              <div className="list-title">{m.owner.name}</div>
              <div className="list-sub">{m.owner.email}</div>
              {m.owner.phone && (
                <a className="small" href={`https://wa.me/${m.owner.phone.slice(1)}`} target="_blank" rel="noopener noreferrer">
                  WhatsApp {m.owner.phone}
                </a>
              )}
            </div>
            <span className={`pill ${m.owner.signedIn ? "badge-green" : "badge-orange"}`}>{m.owner.signedIn ? "Sudah pernah masuk" : "Belum pernah masuk"}</span>
          </li>
        </ul>
      </section>
      <section className="card">
        <div className="card-head">
          <h2>Outlet & tablet</h2>
          <button type="button" className="btn btn-primary" onClick={() => setOpen("outlet")}>
            <Icon name="plus" size={18} /> Add outlet
          </button>
        </div>
        {m.outlets.map((o) => {
          const devices = m.devices.filter((d) => d.outletId === o.id);
          return (
            <div key={o.id} className="stack">
              <div className="badges">
                <strong>{o.name}</strong>
                <Badge>{editions[o.edition]}</Badge>
                <Badge tone="grey">{zoneShort[o.timezone]}</Badge>
                <OnboardingPill state={o.onboarding} />
              </div>
              {!o.onboarding.complete && <Checklist state={o.onboarding} />}
              {devices.length === 0 ? (
                <p className="muted small">Belum ada tablet. Owner memasangnya di backoffice → Cashiers & Devices.</p>
              ) : (
                <ul className="list">
                  {devices.map((d) => (
                    <li key={d.id}>
                      <div className="grow">
                        <div className="list-title">{d.name}</div>
                        <div className="list-sub">
                          {[d.deviceCode, d.appVersion && `versi ${d.appVersion}`, d.lastSyncAt && `sinkron ${formatDateTime(d.lastSyncAt)}`].filter(Boolean).join(" · ")}
                        </div>
                      </div>
                      <DeviceStatus device={d} />
                    </li>
                  ))}
                </ul>
              )}
            </div>
          );
        })}
      </section>
    </>
  );
}

function MerchantView() {
  const params = useSearchParams();
  const id = params.get("id");
  return (
    <>
      <Link href="/merchants/" className="muted small">
        ← Merchants
      </Link>
      {id ? <Detail key={id} id={id} invite={params.has("invite")} /> : <Empty>Pilih merchant dari daftar.</Empty>}
    </>
  );
}

// The id is a query parameter because a static export cannot serve unknown path segments.
export default function MerchantPage() {
  return (
    <Suspense>
      <MerchantView />
    </Suspense>
  );
}
