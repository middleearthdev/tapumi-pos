import type { components } from "@tapumi-pos/api-client";

export type Device = components["schemas"]["AdminDevice"];

export function deviceHasIssue(d: Device): boolean {
  return d.stale || d.rejected > 0;
}

export function DeviceStatus({ device: d }: { device: Device }) {
  return (
    <span className="badges">
      {d.rejected > 0 && <span className="pill badge-red">{d.rejected} transaksi ditolak</span>}
      {d.stale && <span className="pill badge-orange">{d.lastSyncAt ? "Lama tidak sinkron" : "Belum pernah sinkron"}</span>}
      {d.revoked && <span className="pill badge-grey">Dicabut</span>}
      {!d.revoked && !deviceHasIssue(d) && <span className="pill badge-green">Sehat</span>}
    </span>
  );
}
