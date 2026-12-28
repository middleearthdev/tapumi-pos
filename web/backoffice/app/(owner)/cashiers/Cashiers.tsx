"use client";

import { Icon } from "@tapumi-pos/ui/Icon";
import { outletNames, PinStatus, useStaff } from "@/components/staff";
import { Empty, Initials, Loading } from "@tapumi-pos/ui";
import { useOutletSelection, type Outlet } from "@/lib/outlets";

export function Cashiers({ outlet }: { outlet: Outlet }) {
  const { outlets } = useOutletSelection();
  const { members, dialogs, actions, add } = useStaff("cashier", outlet.id);
  if (members === null) return <Loading>Memuat kasir…</Loading>;
  // a cashier without any outlet shows everywhere, otherwise nobody could find and fix them
  const cashiers = members.filter((m) => m.role === "cashier" && (m.outletIds.length === 0 || m.outletIds.includes(outlet.id)));

  return (
    <>
      {dialogs}
      <section className="card">
        <div className="card-head">
          <h2>Kasir</h2>
          <button type="button" className="btn btn-primary" onClick={add}>
            <Icon name="plus" size={18} /> Add cashier
          </button>
        </div>
        {cashiers.length === 0 && <Empty mascot="wave">Belum ada kasir di outlet ini. Pilih Add cashier untuk menambah yang pertama.</Empty>}
        <ul className="list">
          {cashiers.map((m) => (
            <li key={m.id}>
              <Initials name={m.name} />
              <div className="grow">
                <div className="list-title">{m.name}</div>
                <div className="list-sub">{outlets.length > 1 || m.outletIds.length === 0 ? outletNames(m, outlets) : "Kasir"}</div>
              </div>
              <PinStatus member={m} />
              {actions(m)}
            </li>
          ))}
        </ul>
      </section>
    </>
  );
}
