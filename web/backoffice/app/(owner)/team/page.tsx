"use client";

import { useState } from "react";
import { AndroidAppCard } from "@/components/AndroidAppCard";
import { Icon } from "@tapumi-pos/ui/Icon";
import { outletNames, PinStatus, roleLabel, useStaff } from "@/components/staff";
import { Guide, Loading, PageHeader } from "@tapumi-pos/ui";
import { useOutletSelection } from "@/lib/outlets";
import { useSession } from "@/lib/session";

const guide: [string, string][] = [
  ["Add manager", "Isi nama dan pilih outletnya. Kamu mendapat kode aktivasi yang hanya ditampilkan sekali."],
  ["Manager buat PIN", "Di tablet kasir yang online, manager mengetuk namanya, memasukkan kode, lalu membuat PIN 6 angka."],
  ["Yang bisa disetujui manager", "Refund, void item yang sudah dicetak ke dapur, diskon besar, kas keluar di atas batas, buka laci tanpa transaksi, dan koreksi shift."],
  ["Kasir terpisah", "Kasir tidak ditambahkan di sini. Tambahkan di Cashiers & Devices."],
];

export default function TeamPage() {
  const { outlets } = useOutletSelection();
  const { owner } = useSession();
  const { members, dialogs, actions, add } = useStaff("manager", outlets.length === 1 ? outlets[0].id : undefined);
  const [help, setHelp] = useState(false);
  const team = members?.filter((m) => m.role !== "cashier").sort((a, b) => Number(b.role === "owner") - Number(a.role === "owner"));

  return (
    <>
      <PageHeader
        title="Team"
        sub="Manager menyetujui refund, void, dan diskon besar di tablet dengan PIN. Kasir diatur di Cashiers & Devices."
        actions={
          <>
            <button type="button" className="btn" onClick={() => setHelp(true)}>
              <Icon name="info" size={18} /> How it works
            </button>
            <button type="button" className="btn btn-primary" onClick={add}>
              <Icon name="plus" size={18} /> Add manager
            </button>
          </>
        }
      />
      {dialogs}
      {!team ? (
        <Loading>Memuat tim…</Loading>
      ) : (
        <section className="card">
          <table className="team-table">
            <thead>
              <tr>
                <th scope="col">Nama</th>
                <th scope="col">Peran</th>
                <th scope="col">Outlet</th>
                <th scope="col">Status</th>
                <th scope="col">
                  <span className="sr">Aksi</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {team.map((m) => (
                <tr key={m.id}>
                  <td>
                    {m.name} {m.email === owner.email && <span className="muted">(kamu)</span>}
                    {m.email && <div className="list-sub">{m.email}</div>}
                    <div className="list-sub team-role">{roleLabel[m.role]}</div>
                  </td>
                  <td>{roleLabel[m.role]}</td>
                  <td>{outletNames(m, outlets)}</td>
                  <td>
                    <PinStatus member={m} />
                  </td>
                  <td>{actions(m)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>
      )}
      <AndroidAppCard text="Manager memakai aplikasi yang sama dengan kasir, di tablet outlet, dan masuk dengan PIN-nya sendiri." />
      {help && <Guide title="Cara kerja Team" steps={guide} onClose={() => setHelp(false)} />}
    </>
  );
}
