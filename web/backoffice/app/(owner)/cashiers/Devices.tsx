"use client";

import { useCallback, useEffect, useState } from "react";
import QRCode from "qrcode";
import type { components } from "@tapumi-pos/api-client";
import { Icon } from "@tapumi-pos/ui/Icon";
import { MoreMenu } from "@tapumi-pos/ui/MoreMenu";
import { Badge, Dialog, Empty, Loading } from "@tapumi-pos/ui";
import { showSuccess } from "@tapumi-pos/ui/success";
import { api } from "@/lib/api";
import { formatDateTime } from "@tapumi-pos/ui/format";
import { useOutletSelection } from "@/lib/outlets";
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
      <Dialog title="Set up device" onClose={() => onClose(false)}>
        <form className="form" onSubmit={start}>
          <label className="field">
            <span>Device name</span>
            <input value={name} maxLength={50} placeholder="Mis. Kasir depan" onChange={(e) => setName(e.target.value)} required autoFocus />
          </label>
          {error && <p className="error small">{error}</p>}
          <div className="actions">
            <button type="submit" className="btn btn-primary">Show pairing code</button>
            <button type="button" className="btn" onClick={() => onClose(false)}>
              Cancel
            </button>
          </div>
        </form>
      </Dialog>
    );

  if (status === "paired")
    return (
      <Dialog title={`${device?.name ?? name} terpasang`} onClose={() => onClose(true)}>
        <div className="form" role="status">
          <p className="muted">
            Perangkat mendapat kode {device?.deviceCode}. Kode ini muncul di setiap nomor struk dari perangkat tersebut.
          </p>
          <div>
            <button type="button" className="btn btn-primary" onClick={() => onClose(true)}>
              Done
            </button>
          </div>
        </div>
      </Dialog>
    );

  const expired = status === "expired" || left === 0;
  return (
    <Dialog title={`Set up ${name}`} onClose={cancel}>
      <div className="form">
        {expired ? (
          <>
            <p className="muted">Kode sudah kedaluwarsa. Buat kode baru.</p>
            <div className="actions">
              <button type="button" className="btn btn-primary" onClick={() => setPairing(null)}>
                Create new code
              </button>
              <button type="button" className="btn" onClick={() => onClose(false)}>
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
              <button type="button" className="btn" onClick={cancel}>
                Cancel
              </button>
            </div>
          </>
        )}
      </div>
    </Dialog>
  );
}

export function Devices() {
  const { outlet } = useOutletSelection();
  const [devices, setDevices] = useState<Device[] | null>(null);
  const [pairing, setPairing] = useState(false);
  const [revoking, setRevoking] = useState<Device | null>(null);
  const outletId = outlet?.id;

  const reload = useCallback(() => {
    if (!outletId) return;
    api.GET("/v1/backoffice/outlets/{outletId}/devices", { params: { path: { outletId } } }).then(({ data }) => setDevices(data?.items ?? []));
  }, [outletId]);
  useEffect(reload, [reload]);

  if (outlet && devices === null) return <Loading>Memuat perangkat…</Loading>;
  if (!outlet || !devices) return <Empty mascot="laptop">Belum ada outlet.</Empty>;

  async function revoke(d: Device) {
    setRevoking(null);
    const { error } = await api.DELETE("/v1/backoffice/outlets/{outletId}/devices/{deviceId}", { params: { path: { outletId: outlet!.id, deviceId: d.id }, ...header } });
    if (!error) showSuccess("Tablet dicabut", `${d.name} tidak bisa dipakai berjualan sampai dipasang ulang.`);
    reload();
  }

  return (
    <>
      {pairing && (
        <PairingPanel
          outletId={outlet.id}
          onClose={(paired) => {
            setPairing(false);
            if (paired) reload();
          }}
        />
      )}
      {revoking && (
        <Dialog title={`Revoke ${revoking.name}?`} onClose={() => setRevoking(null)}>
          <div className="form">
            <p>Tablet ini tidak bisa dipakai berjualan lagi sampai dipasang ulang. Transaksi yang belum tersinkron tetap ada di tablet.</p>
            <div className="actions">
              <button type="button" className="btn btn-danger" onClick={() => void revoke(revoking)}>
                Yes, revoke
              </button>
              <button type="button" className="btn" onClick={() => setRevoking(null)}>
                Cancel
              </button>
            </div>
          </div>
        </Dialog>
      )}
      <section className="card">
        <div className="card-head">
          <h2>Perangkat kasir</h2>
          <button type="button" className="btn" onClick={() => setPairing(true)}>
            <Icon name="qr" size={18} /> Set up device
          </button>
        </div>
        {devices.length === 0 ? (
          <Empty mascot="wave">Belum ada tablet kasir di outlet ini. Pilih Set up device untuk memasang yang pertama.</Empty>
        ) : (
          <ul className="list">
            {devices.map((d) => (
              <li key={d.id}>
                <span className="kpi-icon badge-brand">
                  <Icon name="device" />
                </span>
                <div className="grow">
                  <div className="list-title">
                    {d.name}
                    {d.revokedAt && <Badge tone="red">Dicabut</Badge>}
                  </div>
                  <div className="list-sub">
                    {d.deviceCode} · {d.lastSyncAt ? `sinkron ${formatDateTime(d.lastSyncAt)}` : "belum pernah sinkron"}
                    {d.appVersion && ` · versi ${d.appVersion}`}
                    {d.revokedAt && ` · dicabut ${formatDateTime(d.revokedAt)}`}
                  </div>
                </div>
                {!d.revokedAt && <MoreMenu label={`Aksi ${d.name}`} actions={[{ label: "Revoke device", danger: true, onSelect: () => setRevoking(d) }]} />}
              </li>
            ))}
          </ul>
        )}
      </section>
    </>
  );
}
