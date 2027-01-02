"use client";

import { useEffect, useRef, useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { showSuccess } from "@tapumi-pos/ui/success";
import { api } from "@/lib/api";
import { toBase64 } from "@/lib/image";
import type { Outlet } from "@/lib/outlets";
import { webClient } from "@/lib/session";
import { parseFieldErrors } from "@tapumi-pos/ui/format";

type Kind = components["schemas"]["OutletImageKind"];

const MAX_BYTES = 1024 * 1024;
const MAX_SIDE = 2000;
const RESIZED_SIDE = 1400;

// Phone photos are larger than the server accepts, so they are scaled down here before upload.
async function prepare(file: File): Promise<Blob> {
  const image = await createImageBitmap(file);
  const small = file.size <= MAX_BYTES && image.width <= MAX_SIDE && image.height <= MAX_SIDE;
  if (small && (file.type === "image/png" || file.type === "image/jpeg")) return file;
  const scale = Math.min(1, RESIZED_SIDE / Math.max(image.width, image.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.max(1, Math.round(image.width * scale));
  canvas.height = Math.max(1, Math.round(image.height * scale));
  const ctx = canvas.getContext("2d");
  if (!ctx) throw new Error("canvas");
  ctx.fillStyle = "#fff";
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.drawImage(image, 0, 0, canvas.width, canvas.height);
  return new Promise((resolve, reject) => canvas.toBlob((b) => (b ? resolve(b) : reject(new Error("canvas"))), "image/jpeg", 0.9));
}

// The stored image as a data URL; undefined without one or while it loads.
export function useOutletImage(outletId: string, kind: Kind, hash: string): string | undefined {
  const [loaded, setLoaded] = useState<{ hash: string; src: string } | null>(null);
  useEffect(() => {
    if (!hash) return;
    let active = true;
    api.GET("/v1/backoffice/outlets/{outletId}/images/{kind}", { params: { path: { outletId, kind } } }).then(({ data }) => {
      if (active && data) setLoaded({ hash, src: `data:${data.contentType};base64,${data.data}` });
    });
    return () => {
      active = false;
    };
  }, [outletId, kind, hash]);
  return hash && loaded?.hash === hash ? loaded.src : undefined;
}

// Saved on its own, apart from the settings form: the tablet downloads it after its next sync.
export function OutletImageField({
  outlet,
  kind,
  label,
  help,
  onSaved,
}: {
  outlet: Outlet;
  kind: Kind;
  label: string;
  help: string;
  onSaved: (o: Outlet) => void;
}) {
  const hash = (kind === "qris" ? outlet.qrisImageHash : outlet.logoImageHash) ?? "";
  const src = useOutletImage(outlet.id, kind, hash);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const input = useRef<HTMLInputElement>(null);
  const path = { outletId: outlet.id, kind };

  async function upload(file: File) {
    setBusy(true);
    setError("");
    try {
      const data = await toBase64(await prepare(file));
      const res = await api.PUT("/v1/backoffice/outlets/{outletId}/images/{kind}", { params: { path, header: webClient }, body: { data } });
      if (res.data) {
        onSaved(res.data);
        showSuccess("Gambar tersimpan", "Tablet kasir memakai gambar baru saat sinkron berikutnya.");
      } else setError(parseFieldErrors(res.error?.detail).data ?? "Gambar belum tersimpan. Coba lagi.");
    } catch {
      setError("Gambar tidak bisa dibaca. Pakai PNG atau JPG.");
    }
    setBusy(false);
  }

  async function remove() {
    setBusy(true);
    setError("");
    const { data } = await api.DELETE("/v1/backoffice/outlets/{outletId}/images/{kind}", { params: { path, header: webClient } });
    if (data) {
      onSaved(data);
      showSuccess("Gambar dihapus");
    } else setError("Gambar belum terhapus. Coba lagi.");
    setBusy(false);
  }

  return (
    <div className="field" role="group" aria-label={label}>
      <span>{label}</span>
      {src && (
        // eslint-disable-next-line @next/next/no-img-element -- a data URL, nothing for next/image to optimize
        <img src={src} alt={label} className={`outlet-image outlet-image-${kind}`} />
      )}
      <span className="actions">
        <button type="button" className="btn btn-sm" disabled={busy} onClick={() => input.current?.click()}>
          {busy ? "Saving…" : hash ? "Replace image" : "Upload image"}
        </button>
        {hash && (
          <button type="button" className="btn btn-sm" disabled={busy} onClick={remove}>
            Remove
          </button>
        )}
      </span>
      <input
        ref={input}
        type="file"
        accept="image/png,image/jpeg"
        hidden
        onChange={(e) => {
          const file = e.target.files?.[0];
          e.target.value = "";
          if (file) void upload(file);
        }}
      />
      {error ? (
        <small className="error" role="alert">
          {error}
        </small>
      ) : (
        <small className="muted">{help}</small>
      )}
    </div>
  );
}
