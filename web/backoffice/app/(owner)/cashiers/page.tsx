"use client";

import { useState } from "react";
import { AndroidAppCard } from "@/components/AndroidAppCard";
import { Icon } from "@tapumi-pos/ui/Icon";
import { Empty, Guide, PageHeader } from "@tapumi-pos/ui";
import { useOutletSelection } from "@/lib/outlets";
import { Cashiers } from "./Cashiers";
import { Devices } from "./Devices";

const guide: [string, string][] = [
  ["Pasang perangkat", "Tekan Set up device untuk menampilkan QR pairing. Di tablet, buka aplikasi kasir, pilih Set up device, lalu scan QR itu atau ketik kodenya. QR berlaku 5 menit dan sekali pakai."],
  ["Add cashier", "Cukup isi nama. Kamu mendapat kode aktivasi yang hanya ditampilkan sekali. Manager ditambahkan di Team."],
  ["Kasir buat PIN", "Di tablet yang online, kasir mengetuk namanya, memasukkan kode aktivasi, lalu membuat PIN 6 angka. Kamu tidak pernah melihat PIN."],
  ["Lupa PIN atau tablet hilang", "Pilih Reset PIN untuk membuat kode baru. Tablet yang hilang cukup dicabut dari daftar perangkat."],
];

export default function CashiersPage() {
  const { outlet } = useOutletSelection();
  const [help, setHelp] = useState(false);
  if (!outlet) return <Empty mascot="laptop">Belum ada outlet.</Empty>;
  return (
    <>
      <PageHeader
        title="Cashiers & Devices"
        sub={`Kasir masuk dengan nama dan PIN di tablet kasir ${outlet.name}.`}
        actions={
          <button type="button" className="btn" onClick={() => setHelp(true)}>
            <Icon name="info" size={18} /> How it works
          </button>
        }
      />
      <ol className="till-flow" aria-label="Alur kasir">
        <li>
          <strong>Pasang perangkat</strong>
          <span>Tablet baru scan QR pairing dari halaman ini.</span>
        </li>
        <li>
          <strong>Add cashier</strong>
          <span>Cukup nama. Kamu mendapat kode aktivasi.</span>
        </li>
        <li>
          <strong>Kasir buat PIN</strong>
          <span>Di tablet: ketuk nama, masukkan kode, buat PIN.</span>
        </li>
        <li>
          <strong>Open shift</strong>
          <span>Nama + PIN. Terkunci sendiri setelah {outlet.idleLockMinutes} menit diam.</span>
        </li>
      </ol>
      <div className="till-layout">
        <Cashiers outlet={outlet} />
        <Devices />
      </div>
      <AndroidAppCard text="Pasang aplikasi di tablet Android outlet, lalu pilih Set up device dan scan QR pairing dari halaman ini." />
      {help && (
        <Guide title="Cara kerja kasir & perangkat" steps={guide} onClose={() => setHelp(false)} />
      )}
    </>
  );
}
