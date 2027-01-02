"use client";

import { useCallback, useEffect, useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { MoreMenu } from "@tapumi-pos/ui/MoreMenu";
import { Dialog, SwitchRow } from "@tapumi-pos/ui";
import { showSuccess } from "@tapumi-pos/ui/success";
import { api } from "@/lib/api";
import { formatDateTime, parseFieldErrors } from "@tapumi-pos/ui/format";
import { useOutletSelection, type Outlet } from "@/lib/outlets";
import { webClient } from "@/lib/session";

export type Member = components["schemas"]["StaffMember"];
type Role = components["schemas"]["StaffRole"];
type Activation = components["schemas"]["StaffActivation"];

const header = { header: webClient };
export const roleLabel: Record<Role, string> = { owner: "Owner", manager: "Manager", cashier: "Kasir" };
const pinLabel: Record<Member["pinStatus"], string> = {
  none: "Belum ada PIN",
  activation_pending: "Menunggu aktivasi",
  set: "PIN aktif",
};

const pinTone: Record<Member["pinStatus"], string> = { none: "badge-orange", activation_pending: "badge-orange", set: "badge-green" };

type Draft = { name: string; role: Role; outletIds: string[]; active: boolean };

function MemberForm({
  member,
  addRole,
  outletId,
  outlets,
  onDone,
}: {
  member: Member | null;
  addRole: Role;
  outletId?: string;
  outlets: Outlet[];
  onDone: (saved?: Member) => void;
}) {
  const [form, setForm] = useState<Draft>(
    member
      ? { name: member.name, role: member.role, outletIds: member.outletIds, active: member.active }
      : { name: "", role: addRole, outletIds: outletId ? [outletId] : [], active: true },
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
    <Dialog title={member ? `Edit ${member.name}` : `Add ${addRole}`} onClose={() => onDone()}>
      <form className="form" onSubmit={save}>
        <div className="form-row">
          <label className="field">
            <span>Name</span>
            <input value={form.name} maxLength={60} onChange={(e) => setForm({ ...form, name: e.target.value })} required autoFocus />
            {errors.name && <small className="error">{errors.name}</small>}
          </label>
          {member && (
            <label className="field">
              <span>Role</span>
              <select value={form.role} disabled={isOwner} onChange={(e) => setForm({ ...form, role: e.target.value as Role })}>
                {isOwner && <option value="owner">Owner</option>}
                <option value="cashier">Kasir</option>
                <option value="manager">Manager</option>
              </select>
              <small className="muted">Manager bisa menyetujui refund, void, dan diskon besar dengan PIN-nya.</small>
              {errors.role && <small className="error">{errors.role}</small>}
            </label>
          )}
        </div>
        <div>
          <h2>Outlets</h2>
          <p className="muted small" style={{ marginBottom: 8 }}>Staf hanya bisa masuk dengan PIN di tablet outlet yang dipilih.</p>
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
          <SwitchRow label="Aktif" help="Menonaktifkan juga menghapus PIN." checked={form.active} onChange={(active) => setForm({ ...form, active })} />
        )}
        <div className="actions">
          <button type="submit" className="btn btn-primary">Save</button>
          <button type="button" className="btn" onClick={() => onDone()}>
            Cancel
          </button>
        </div>
      </form>
    </Dialog>
  );
}

function ActivationBox({ member, activation, onClose }: { member: Member; activation: Activation; onClose: () => void }) {
  return (
    <Dialog title={`PIN code for ${member.name}`} onClose={onClose}>
      <div className="form" role="status">
        <div className="code">{activation.code.replace(/(\d{4})(\d{4})/, "$1 $2")}</div>
        <p className="muted">
          Di tablet kasir, ketuk nama {member.name}, masukkan kode ini, lalu buat PIN baru 6 angka. Kode hanya
          ditampilkan sekali dan berlaku sampai {formatDateTime(activation.expiresAt)}. Tablet harus online saat aktivasi.
        </p>
        <div>
          <button type="button" className="btn btn-primary btn-sm" onClick={onClose}>
            Done
          </button>
        </div>
      </div>
    </Dialog>
  );
}

// Staff list with its form, PIN code and reset dialogs, shared by Team and Cashiers & Devices.
export function useStaff(addRole: "cashier" | "manager", outletId?: string) {
  const { outlets } = useOutletSelection();
  const [members, setMembers] = useState<Member[] | null>(null);
  const [editing, setEditing] = useState<Member | "new" | null>(null);
  const [resetting, setResetting] = useState<Member | null>(null);
  const [activation, setActivation] = useState<{ member: Member; activation: Activation } | null>(null);

  const reload = useCallback(() => {
    api.GET("/v1/backoffice/staff").then(({ data }) => setMembers(data?.items ?? []));
  }, []);
  useEffect(reload, [reload]);

  async function issue(member: Member) {
    const { data } = await api.POST("/v1/backoffice/staff/{staffId}/activation", { params: { path: { staffId: member.id }, ...header } });
    if (data) {
      setActivation({ member, activation: data });
      reload();
    }
  }

  const dialogs = (
    <>
      {activation && <ActivationBox {...activation} onClose={() => setActivation(null)} />}
      {editing && (
        <MemberForm
          key={editing === "new" ? "new" : editing.id}
          addRole={addRole}
          outletId={outletId}
          member={editing === "new" ? null : editing}
          outlets={outlets}
          onDone={(saved) => {
            const added = editing === "new";
            setEditing(null);
            if (!saved) return;
            // new staff need a PIN code next, so it is shown right away
            if (added) void issue(saved);
            else showSuccess("Data staf tersimpan");
            reload();
          }}
        />
      )}
      {resetting && (
        <Dialog title={`Reset PIN ${resetting.name}?`} onClose={() => setResetting(null)}>
          <div className="form">
            <p>PIN lama langsung tidak berlaku. Kamu mendapat kode baru untuk {resetting.name}.</p>
            <div className="actions">
              <button
                type="button"
                className="btn btn-danger"
                onClick={() => {
                  setResetting(null);
                  void issue(resetting);
                }}
              >
                Yes, reset PIN
              </button>
              <button type="button" className="btn" onClick={() => setResetting(null)}>
                Cancel
              </button>
            </div>
          </div>
        </Dialog>
      )}
    </>
  );

  const actions = (m: Member) => (
    <MoreMenu
      label={`Aksi ${m.name}`}
      actions={[
        { label: "Edit", onSelect: () => setEditing(m) },
        {
          label: { set: "Reset PIN", activation_pending: "New PIN code", none: "Create PIN code" }[m.pinStatus],
          disabled: !m.active,
          onSelect: () => (m.pinStatus === "set" ? setResetting(m) : void issue(m)),
        },
      ]}
    />
  );

  return { members, dialogs, actions, add: () => setEditing("new") };
}

export function PinStatus({ member }: { member: Member }) {
  const lock = member.lastPinLockout;
  return (
    <>
      <span className={`pill ${member.active ? pinTone[member.pinStatus] : "badge-red"}`}>{member.active ? pinLabel[member.pinStatus] : "Nonaktif"}</span>
      {lock && (
        <div className="list-sub error">
          PIN salah 5 kali di {lock.deviceName}, {formatDateTime(lock.occurredAt)}
        </div>
      )}
    </>
  );
}

export function outletNames(member: Member, outlets: Outlet[]): string {
  const names = outlets.filter((o) => member.outletIds.includes(o.id)).map((o) => o.name);
  return names.length === 0 ? "Belum di outlet mana pun" : names.join(", ");
}
