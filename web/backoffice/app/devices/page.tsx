"use client";

import { Suspense, useCallback, useEffect, useState } from "react";
import QRCode from "qrcode";
import type { components } from "@tapumi-pos/api-client";
import { AppShell } from "@/components/AppShell";
import { api } from "@/lib/api";
import { formatDateTime } from "@/lib/format";
import { OutletPicker, useOutletSelection } from "@/lib/outlets";
import { webClient } from "@/lib/session";

type Device = components["schemas"]["OutletDevice"];
type Pairing = components["schemas"]["DevicePairing"];

const header = { header: webClient };

function useCountdown(until: string | null): number {
  const [left, setLeft] = useState(0);
  useEffect(() => {
    if (!until) return;
    const tick = () => setLeft(Math.max(0, Math.round((new Date(until).getTime() - Date.now()) / 1000)));
    tick();
    const t = setInterval(tick, 1000);
    return () => clearInterval(t);
  }, [until]);
  return left;
}

function PairingPanel({ outletId, onClose }: { outletId: string; onClose: (paired: boolean) => void }) {
  const [name, setName] = useState("");
  const [pairing, setPairing] = useState<Pairing | null>(null);
  const [qr, setQr] = useState("");
  const [status, setStatus] = useState<"pending" | "paired" | "expired">("pending");
  const [device, setDevice] = useState<Device | null>(null);
  const [error, setError] = useState("");
  const left = useCountdown(pairing?.expiresAt ?? null);

  useEffect(() => {
    if (!pairing || status !== "pending") return;
    const t = setInterval(async () => {
      const { data } = await api.GET("/v1/backoffice/outlets/{outletId}/device-pairings/{pairingId}", {
        params: { path: { outletId, pairingId: pairing.pairingId } },
      });
      if (!data) return;
      setStatus(data.status);
      if (data.device) setDevice(data.device);
    }, 2000);
    return () => clearInterval(t);
  }, [pairing, status, outletId]);

  async function start(e: React.FormEvent) {
    e.preventDefault();
    setError("");
    const { data } = await api.POST("/v1/backoffice/outlets/{outletId}/device-pairings", {
      params: { path: { outletId }, ...header },
      body: { name },
    });
    if (!data) {
      setError("Kode belum bisa dibuat. Coba lagi.");
      return;
    }
    setQr(await QRCode.toDataURL(data.qrPayload, { margin: 1, width: 440, errorCorrectionLevel: "M" }));
    setStatus("pending");
    setPairing(data);
  }

  async function cancel() {
    if (pairing && status === "pending") {
      await api.DELETE("/v1/backoffice/outlets/{outletId}/device-pairings/{pairingId}", {
        params: { path: { outletId, pairingId: pairing.pairingId }, ...header },
      });
    }
    onClose(false);
  }

  if (!pairing)
    return (
      <form className="panel editor stack" onSubmit={start}>
        <h2>Set up device</h2>
        <label className="field">
          <span>Device name</span>
          <input value={name} maxLength={50} placeholder="Mis. Kasir depan" onChange={(e) => setName(e.target.value)} required autoFocus />
        </label>
        {error && <p className="error small">{error}</p>}
        <div className="actions">
          <button type="submit">Show pairing code</button>
          <button type="button" className="ghost" onClick={() => onClose(false)}>
            Cancel
          </button>
        </div>
      </form>
    );

  if (status === "paired")
    return (
      <section className="panel editor stack" role="status">
        <h2>{device?.name ?? name} terpasang</h2>
        <p className="muted">
          Perangkat mendapat kode {device?.deviceCode}. Kode ini muncul di setiap nomor struk dari perangkat tersebut.
        </p>
        <div>
          <button type="button" onClick={() => onClose(true)}>
            Done
          </button>
        </div>
      </section>
    );

  const expired = status === "expired" || left === 0;
  return (
    <section className="panel editor stack">
      <h2>Set up {name}</h2>
      {expired ? (
        <>
          <p className="muted">Kode sudah kedaluwarsa. Buat kode baru.</p>
          <div className="actions">
            <button type="button" onClick={() => setPairing(null)}>
              Create new code
            </button>
            <button type="button" className="ghost" onClick={() => onClose(false)}>
              Close
            </button>
          </div>
        </>
      ) : (
        <>
          <div className="qr">
            {/* eslint-disable-next-line @next/next/no-img-element -- data URL from the qrcode library, no optimisation needed */}
            <img src={qr} alt={`QR code pairing ${pairing.code}`} />
            <div className="stack">
              <p>Di tablet kasir, buka aplikasi lalu pilih Set up device. Pindai QR ini atau ketik kodenya:</p>
              <div className="code">{pairing.code}</div>
              <p className="muted small">
                Berlaku {Math.floor(left / 60)}:{String(left % 60).padStart(2, "0")} lagi, sekali pakai. Menunggu perangkat…
              </p>
            </div>
          </div>
          <div>
            <button type="button" className="ghost" onClick={cancel}>
              Cancel
            </button>
          </div>
        </>
      )}
    </section>
  );
}

function RevokeButton({ onConfirm }: { onConfirm: () => void }) {
  const [asking, setAsking] = useState(false);
  if (!asking)
    return (
      <button type="button" className="ghost small" onClick={() => setAsking(true)}>
        Revoke
      </button>
    );
  return (
    <span className="actions">
      <span className="small muted">Transaksi yang belum tersinkron tetap ada di tablet.</span>
      <button type="button" className="danger small" onClick={onConfirm}>
        Yes, revoke
      </button>
      <button type="button" className="ghost small" onClick={() => setAsking(false)}>
        Cancel
      </button>
    </span>
  );
}

function Devices() {
  const { outlets, outlet, select } = useOutletSelection();
  const [devices, setDevices] = useState<Device[] | null>(null);
  const [pairing, setPairing] = useState(false);
  const outletId = outlet?.id;

  const reload = useCallback(() => {
    if (!outletId) return;
    api.GET("/v1/backoffice/outlets/{outletId}/devices", { params: { path: { outletId } } }).then(({ data }) => setDevices(data?.items ?? []));
  }, [outletId]);
  useEffect(reload, [reload]);

  if (outlets === null || (outlet && devices === null)) return <p className="muted">Memuat perangkat…</p>;
  if (!outlet || !devices) return <p className="muted">Belum ada outlet.</p>;

  async function revoke(d: Device) {
    await api.DELETE("/v1/backoffice/outlets/{outletId}/devices/{deviceId}", { params: { path: { outletId: outlet!.id, deviceId: d.id }, ...header } });
    reload();
  }

  return (
    <div className="stack">
      <div className="toolbar">
        <h1 style={{ margin: 0 }}>Devices</h1>
        {!pairing && (
          <button type="button" onClick={() => setPairing(true)}>
            Set up device
          </button>
        )}
      </div>
      <OutletPicker outlets={outlets} outlet={outlet} select={select} />
      {pairing && (
        <PairingPanel
          outletId={outlet.id}
          onClose={(paired) => {
            setPairing(false);
            if (paired) reload();
          }}
        />
      )}
      <section className="panel">
        {devices.length === 0 ? (
          <p className="muted">Belum ada tablet kasir di outlet ini. Pilih Set up device untuk memasang yang pertama.</p>
        ) : (
          <ul className="list">
            {devices.map((d) => (
              <li key={d.id}>
                <div className="grow">
                  <strong>{d.name}</strong> <span className="tag">{d.deviceCode}</span>
                  {d.revokedAt && <span className="tag off">Dicabut</span>}
                  <div className="muted small">
                    Sinkron terakhir {formatDateTime(d.lastSyncAt)}
                    {d.appVersion && ` · versi ${d.appVersion}`}
                    {d.revokedAt && ` · dicabut ${formatDateTime(d.revokedAt)}`}
                  </div>
                </div>
                {!d.revokedAt && <RevokeButton onConfirm={() => revoke(d)} />}
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}

export default function DevicesPage() {
  return (
    <AppShell>
      <Suspense>
        <Devices />
      </Suspense>
    </AppShell>
  );
}
