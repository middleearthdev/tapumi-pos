"use client";

import { Suspense, useCallback, useEffect, useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { AppShell } from "@/components/AppShell";
import { api } from "@/lib/api";
import { formatDateTime, parseFieldErrors } from "@/lib/format";
import { useOutletSelection, type Outlet } from "@/lib/outlets";
import { webClient } from "@/lib/session";

type Member = components["schemas"]["StaffMember"];
type Role = components["schemas"]["StaffRole"];
type Activation = components["schemas"]["StaffActivation"];

const header = { header: webClient };
const roleLabel: Record<Role, string> = { owner: "Owner", manager: "Manager", cashier: "Cashier" };
const pinLabel: Record<Member["pinStatus"], string> = {
  none: "Belum ada PIN",
  activation_pending: "Menunggu aktivasi",
  set: "PIN aktif",
};

type Draft = { name: string; role: Role; outletIds: string[]; active: boolean };

function MemberForm({
  member,
  outlets,
  onDone,
}: {
  member: Member | null;
  outlets: Outlet[];
  onDone: (saved?: Member) => void;
}) {
  const [form, setForm] = useState<Draft>(
    member
      ? { name: member.name, role: member.role, outletIds: member.outletIds, active: member.active }
      : { name: "", role: "cashier", outletIds: outlets.length === 1 ? [outlets[0].id] : [], active: true },
  );
  const [errors, setErrors] = useState<Record<string, string>>({});
  const isOwner = member?.role === "owner";

  async function save(e: React.FormEvent) {
    e.preventDefault();
    const { data, error } = member
      ? await api.PUT("/v1/backoffice/staff/{staffId}", { params: { path: { staffId: member.id }, ...header }, body: form })
      : await api.POST("/v1/backoffice/staff", { params: header, body: { name: form.name, role: form.role, outletIds: form.outletIds } });
    if (data) onDone(data);
    else setErrors(error?.code === "validation_failed" ? parseFieldErrors(error.detail) : { name: "Belum tersimpan. Coba lagi." });
  }

  return (
    <form className="panel editor stack" onSubmit={save}>
      <h2>{member ? `Edit ${member.name}` : "Add staff"}</h2>
      <div className="row">
        <label className="field">
          <span>Name</span>
          <input value={form.name} maxLength={60} onChange={(e) => setForm({ ...form, name: e.target.value })} required autoFocus />
          {errors.name && <small className="error">{errors.name}</small>}
        </label>
        <label className="field">
          <span>Role</span>
          <select value={form.role} disabled={isOwner} onChange={(e) => setForm({ ...form, role: e.target.value as Role })}>
            {isOwner && <option value="owner">Owner</option>}
            <option value="cashier">Cashier</option>
            <option value="manager">Manager</option>
          </select>
          <small className="muted">Manager bisa menyetujui refund, void, dan diskon besar dengan PIN-nya.</small>
          {errors.role && <small className="error">{errors.role}</small>}
        </label>
      </div>
      <div>
        <strong>Outlets</strong>
        <p className="muted small">Staf hanya bisa masuk dengan PIN di tablet outlet yang dipilih.</p>
        <div className="checks">
          {outlets.map((o) => (
            <label key={o.id} className="check">
              <input
                type="checkbox"
                checked={form.outletIds.includes(o.id)}
                onChange={(e) =>
                  setForm({ ...form, outletIds: e.target.checked ? [...form.outletIds, o.id] : form.outletIds.filter((x) => x !== o.id) })
                }
              />
              {o.name}
            </label>
          ))}
        </div>
        {errors.outletIds && <small className="error">{errors.outletIds}</small>}
      </div>
      {member && !isOwner && (
        <label className="check">
          <input type="checkbox" checked={form.active} onChange={(e) => setForm({ ...form, active: e.target.checked })} />
          Aktif (menonaktifkan juga menghapus PIN)
        </label>
      )}
      <div className="actions">
        <button type="submit">Save</button>
        <button type="button" className="ghost" onClick={() => onDone()}>
          Cancel
        </button>
      </div>
    </form>
  );
}

function ActivationBox({ member, activation, onClose }: { member: Member; activation: Activation; onClose: () => void }) {
  return (
    <section className="panel editor stack" role="status">
      <h2>PIN code for {member.name}</h2>
      <div className="code">{activation.code.replace(/(\d{4})(\d{4})/, "$1 $2")}</div>
      <p className="muted">
        Di tablet kasir, ketuk nama {member.name}, pilih Activate PIN, lalu masukkan kode ini dan PIN baru 6 angka. Kode hanya
        ditampilkan sekali dan berlaku sampai {formatDateTime(activation.expiresAt)}. Tablet harus online saat aktivasi.
      </p>
      <div>
        <button type="button" className="small" onClick={onClose}>
          Done
        </button>
      </div>
    </section>
  );
}

function Team() {
  const { outlets } = useOutletSelection();
  const [members, setMembers] = useState<Member[] | null>(null);
  const [editing, setEditing] = useState<Member | "new" | null>(null);
  const [activation, setActivation] = useState<{ member: Member; activation: Activation } | null>(null);

  const reload = useCallback(() => {
    api.GET("/v1/backoffice/staff").then(({ data }) => setMembers(data?.items ?? []));
  }, []);
  useEffect(reload, [reload]);

  if (members === null || outlets === null) return <p className="muted">Memuat tim…</p>;
  const outletName = new Map(outlets.map((o) => [o.id, o.name]));

  async function issue(member: Member) {
    const { data } = await api.POST("/v1/backoffice/staff/{staffId}/activation", { params: { path: { staffId: member.id }, ...header } });
    if (data) {
      setActivation({ member, activation: data });
      reload();
    }
  }

  return (
    <div className="stack">
      <div className="toolbar">
        <h1 style={{ margin: 0 }}>Team</h1>
        <button type="button" onClick={() => setEditing("new")}>
          Add staff
        </button>
      </div>
      <p className="muted small">Kasir dan manager masuk ke tablet dengan PIN 6 angka. Owner tidak pernah melihat PIN staf.</p>
      {activation && <ActivationBox {...activation} onClose={() => setActivation(null)} />}
      {editing && (
        <MemberForm
          key={editing === "new" ? "new" : editing.id}
          member={editing === "new" ? null : editing}
          outlets={outlets}
          onDone={(saved) => {
            setEditing(null);
            if (saved) reload();
          }}
        />
      )}
      <section className="panel">
        <ul className="list">
          {members.map((m) => (
            <li key={m.id}>
              <div className="grow">
                <strong>{m.name}</strong> <span className="tag">{roleLabel[m.role]}</span>
                {!m.active && <span className="tag off">Nonaktif</span>}
                <div className="muted small">
                  {m.email ? `${m.email} · ` : ""}
                  {m.outletIds.length === 0 ? "Belum di outlet mana pun" : m.outletIds.map((o) => outletName.get(o)).join(", ")}
                  {m.active && ` · ${pinLabel[m.pinStatus]}`}
                </div>
              </div>
              {m.active && (
                <button type="button" className="ghost small" onClick={() => issue(m)}>
                  {{ set: "Reset PIN", activation_pending: "New PIN code", none: "Create PIN code" }[m.pinStatus]}
                </button>
              )}
              <button type="button" className="ghost small" onClick={() => setEditing(m)}>
                Edit
              </button>
            </li>
          ))}
        </ul>
      </section>
    </div>
  );
}

export default function TeamPage() {
  return (
    <AppShell>
      <Suspense>
        <Team />
      </Suspense>
    </AppShell>
  );
}
