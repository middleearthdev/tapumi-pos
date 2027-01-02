"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { Empty, Initials, Loading, PageHeader } from "@tapumi-pos/ui";
import { formatDateTime } from "@tapumi-pos/ui/format";
import { Icon } from "@tapumi-pos/ui/Icon";
import { MoreMenu } from "@tapumi-pos/ui/MoreMenu";
import { OnboardingPill, OnboardingTrack, nextStep, type StepKey } from "@/components/Checklist";
import { DeviceStatus, type Device } from "@/components/DeviceStatus";
import { InviteDialog } from "@/components/InviteDialog";
import { FormDialog, reasonField, zoneShort, type Zone } from "@/components/form";
import { showSuccess } from "@tapumi-pos/ui/success";
import { api, header, saveErrors } from "@/lib/api";
import { auditText } from "@/lib/audit";
import { useLoad } from "@/lib/useLoad";

type Merchant = components["schemas"]["AdminMerchant"];
type Open = "rename" | "owner" | "outlet" | "active" | "invite" | null;

const editions = { counter: "Counter", table: "Table", bakery: "Bakery" };
const activityRows = 5;

const waUrl = (phone: string) => `https://wa.me/${phone.slice(1)}`;
// +6281234567890 reads as +62 812 3456 7890; other countries stay as stored
const readablePhone = (phone: string) => phone.replace(/^(\+62)(\d{3})(\d{4})(\d+)$/, "$1 $2 $3 $4");

const stepHelp: Record<StepKey, (outlet: string) => [string, string]> = {
  ownerSignedIn: () => ["Owner belum pernah masuk", "Kirim undangan supaya owner bisa masuk ke backoffice dan mulai mengisi menu."],
  menuFilled: (outlet) => [`Menu ${outlet} masih kosong`, "Ingatkan owner untuk mengisinya di backoffice → Menu."],
  devicePaired: (outlet) => [`${outlet} belum punya tablet`, "Owner memasangnya di backoffice → Cashiers & Devices."],
  pinReady: (outlet) => [`Belum ada PIN di ${outlet}`, "Kasir baru bisa berjualan setelah membuat PIN di tablet."],
  firstSale: (outlet) => [`${outlet} belum mencatat penjualan`, "Semuanya sudah siap. Tanyakan ke owner apakah ada kendala di kasir."],
};

// The one thing that holds this merchant back, with the button that moves it forward.
function NextStep({ merchant: m, onInvite, onActivate }: { merchant: Merchant; onInvite: () => void; onActivate: () => void }) {
  if (!m.active)
    return (
      <section className="next-step" data-tone="grey">
        <span className="kpi-icon badge-grey">
          <Icon name="lock" size={22} />
        </span>
        <div className="grow">
          <h2>Merchant ini nonaktif</h2>
          <p>Owner tidak bisa membuka backoffice. Tablet yang sudah terpasang tetap bisa berjualan.</p>
        </div>
        <button type="button" className="btn btn-primary" onClick={onActivate}>
          Activate
        </button>
      </section>
    );
  const outlet = m.outlets.find((o) => !o.onboarding.complete);
  const step = outlet && nextStep(outlet.onboarding);
  if (!outlet || !step) return null;
  const [title, help] = stepHelp[step](outlet.name);
  return (
    <section className="next-step">
      <span className="kpi-icon">
        <Icon name="info" size={22} />
      </span>
      <div className="grow">
        <h2>{title}</h2>
        <p>{help}</p>
      </div>
      {step === "ownerSignedIn" ? (
        <button type="button" className="btn btn-primary" onClick={onInvite}>
          Invite owner
        </button>
      ) : (
        m.owner.phone && (
          <a className="btn btn-primary" href={waUrl(m.owner.phone)} target="_blank" rel="noopener noreferrer">
            <Icon name="chat" size={18} /> Open WhatsApp
          </a>
        )
      )}
    </section>
  );
}

function OutletCard({ outlet: o, devices }: { outlet: Merchant["outlets"][number]; devices: Device[] }) {
  return (
    <section className="card stack">
      <div className="outlet-head">
        <span className="kpi-icon badge-brand">
          <Icon name="store" size={22} />
        </span>
        <div className="grow">
          <h2>{o.name}</h2>
          <p className="muted small">
            {editions[o.edition]} · {zoneShort[o.timezone]} · dibuat {formatDateTime(o.createdAt)}
          </p>
        </div>
        <OnboardingPill state={o.onboarding} />
      </div>
      {!o.onboarding.complete && <OnboardingTrack state={o.onboarding} />}
      <div className="outlet-devices">
        <h3>Tablet</h3>
        {devices.length === 0 ? (
          <p className="muted small">Belum ada tablet yang terpasang.</p>
        ) : (
          <ul className="list">
            {devices.map((d) => (
              <li key={d.id}>
                <Icon name="device" />
                <div className="grow">
                  <div className="list-title">
                    {d.name} <span className="muted">{d.deviceCode}</span>
                  </div>
                  <div className="list-sub">
                    {[d.lastSyncAt ? `Sinkron ${formatDateTime(d.lastSyncAt)}` : "Belum pernah sinkron", d.appVersion && `versi ${d.appVersion}`].filter(Boolean).join(" · ")}
                  </div>
                </div>
                <DeviceStatus device={d} />
              </li>
            ))}
          </ul>
        )}
      </div>
    </section>
  );
}

function OwnerCard({ owner, onChange }: { owner: Merchant["owner"]; onChange: () => void }) {
  return (
    <section className="card stack">
      <div className="card-head flush">
        <h2>Owner</h2>
        <span className={`pill ${owner.signedIn ? "badge-green" : "badge-orange"}`}>{owner.signedIn ? "Sudah masuk" : "Belum pernah masuk"}</span>
      </div>
      <div className="owner">
        <Initials name={owner.name} />
        <div className="grow">
          <div className="list-title">{owner.name}</div>
          <div className="muted small">{owner.email}</div>
          {owner.phone && <div className="muted small">{readablePhone(owner.phone)}</div>}
        </div>
      </div>
      <div className="actions">
        {owner.phone && (
          <a className="btn btn-sm" href={waUrl(owner.phone)} target="_blank" rel="noopener noreferrer">
            <Icon name="chat" size={16} /> WhatsApp
          </a>
        )}
        <button type="button" className="btn btn-sm" onClick={onChange}>
          Change owner
        </button>
      </div>
    </section>
  );
}

function Activity({ merchantId }: { merchantId: string }) {
  const { data, failed } = useLoad(() => api.GET("/v1/admin/audit", { params: { query: { merchantId } } }));
  return (
    <section className="card">
      <div className="card-head">
        <h2>Aktivitas admin</h2>
        <Link href="/audit" className="small">
          Audit Log
        </Link>
      </div>
      {failed ? (
        <p className="muted small">Aktivitas tidak bisa dimuat. Muat ulang halaman.</p>
      ) : !data ? (
        <Loading>Memuat aktivitas…</Loading>
      ) : data.items.length === 0 ? (
        <p className="muted small">Belum ada aktivitas.</p>
      ) : (
        <ul className="list">
          {data.items.slice(0, activityRows).map((e) => (
            <li key={e.id}>
              <div className="grow">
                <div className="list-title">{auditText(e)}</div>
                {e.detail && <div className="list-sub">{e.detail}</div>}
                {e.reason && <div className="list-sub">Alasan: {e.reason}</div>}
                <div className="list-sub">
                  {e.adminName || "Lewat server"} · {formatDateTime(e.createdAt)}
                </div>
              </div>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

function Detail({ id, invite }: { id: string; invite: boolean }) {
  const router = useRouter();
  const params = { path: { merchantId: id } };
  const write = { ...params, ...header };
  const { data: m, setData, failed } = useLoad<Merchant>(() => api.GET("/v1/admin/merchants/{merchantId}", { params }));
  const [open, setOpen] = useState<Open>(invite ? "invite" : null);
  // remounts the activity card, so a saved change shows up there
  const [saves, setSaves] = useState(0);
  const close = () => {
    setOpen(null);
    // a reload must not open the invitation again
    if (invite) router.replace(`/merchants/detail/?id=${id}`);
  };

  if (failed) return <Empty>Merchant tidak ditemukan atau server tidak bisa dihubungi.</Empty>;
  if (!m) return <Loading>Memuat merchant…</Loading>;

  // Shows the saved merchant and closes the dialog, or returns the field errors.
  const saved = (r: { data?: Merchant; error?: { code?: string; detail?: string } }, done: string, field?: string) => {
    if (!r.data) return saveErrors(r.error, field);
    setData(r.data);
    setSaves((n) => n + 1);
    close();
    showSuccess(done);
    return null;
  };
  const update = (body: { name: string; active: boolean; reason?: string }) => api.PUT("/v1/admin/merchants/{merchantId}", { params: write, body });

  return (
    <>
      <PageHeader
        title={m.name}
        badge={<span className={`pill ${m.active ? "badge-green" : "badge-grey"}`}>{m.active ? "Aktif" : "Nonaktif"}</span>}
        sub={`Terdaftar ${formatDateTime(m.createdAt)} · ${m.outlets.length} outlet · ${m.devices.filter((d) => !d.revoked).length} tablet`}
        actions={
          <>
            <button type="button" className="btn" onClick={() => setOpen("outlet")}>
              <Icon name="plus" size={18} /> Add outlet
            </button>
            <MoreMenu
              label={`Aksi lain untuk ${m.name}`}
              actions={[
                { label: "Rename", onSelect: () => setOpen("rename") },
                { label: m.active ? "Deactivate" : "Activate", danger: m.active, onSelect: () => setOpen("active") },
              ]}
            />
          </>
        }
      />
      {open === "rename" && (
        <FormDialog
          title="Rename merchant"
          fields={[{ name: "name", label: "Business name", max: 100, value: m.name }]}
          onClose={close}
          onSave={async (v) => saved(await update({ name: v.name, active: m.active }), "Nama merchant tersimpan")}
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
          onSave={async (v) => saved(await api.PUT("/v1/admin/merchants/{merchantId}/owner", { params: write, body: { name: v.name, email: v.email, phone: v.phone, reason: v.reason } }), "Data owner tersimpan", "email")}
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
            saved(await api.POST("/v1/admin/merchants/{merchantId}/outlets", { params: write, body: { name: v.name, timezone: v.timezone as Zone } }), "Outlet ditambahkan")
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
          onSave={async (v) => saved(await update({ name: m.name, active: !m.active, reason: v.reason }), m.active ? "Merchant dinonaktifkan" : "Merchant diaktifkan")}
        />
      )}
      {open === "invite" && <InviteDialog merchant={m} onClose={close} />}
      <NextStep merchant={m} onInvite={() => setOpen("invite")} onActivate={() => setOpen("active")} />
      <div className="merchant-layout">
        <div className="stack">
          {m.outlets.length === 0 && (
            <section className="card">
              <Empty>Belum ada outlet. Pilih Add outlet untuk menambahkan yang pertama.</Empty>
            </section>
          )}
          {m.outlets.map((o) => (
            <OutletCard key={o.id} outlet={o} devices={m.devices.filter((d) => d.outletId === o.id)} />
          ))}
        </div>
        <div className="stack">
          <OwnerCard owner={m.owner} onChange={() => setOpen("owner")} />
          <Activity key={saves} merchantId={m.id} />
        </div>
      </div>
    </>
  );
}

function MerchantView() {
  const params = useSearchParams();
  const id = params.get("id");
  return (
    <>
      <Link href="/merchants/" className="back-link">
        <Icon name="back" size={16} /> Merchants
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
