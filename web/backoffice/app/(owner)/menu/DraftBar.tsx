"use client";

import { useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { Dialog } from "@tapumi-pos/ui";
import { formatDateTime } from "@tapumi-pos/ui/format";
import { showSuccess } from "@tapumi-pos/ui/success";
import { api } from "@/lib/api";
import { webClient } from "@/lib/session";

type Catalog = components["schemas"]["Catalog"];

function summary({ changes: c }: Catalog): string {
  const parts = [
    c.addedItems.length > 0 && `${c.addedItems.length} item baru`,
    c.updatedItems.length > 0 && `${c.updatedItems.length} item diubah`,
    c.removedItems.length > 0 && `${c.removedItems.length} item dihapus`,
    c.structure && "kategori atau urutan berubah",
    c.modifierGroups && "grup Tambahan berubah",
  ].filter(Boolean);
  return parts.join(", ");
}

function Names({ title, names }: { title: string; names: string[] }) {
  if (names.length === 0) return null;
  return (
    <div>
      <h3>{title}</h3>
      <ul className="change-names">
        {names.map((n, i) => (
          <li key={`${n}-${i}`}>{n}</li>
        ))}
      </ul>
    </div>
  );
}

// Everything the owner edits stays here until Publish; tablets keep the published menu.
export function DraftBar({ outletId, catalog, disabled, onChange }: { outletId: string; catalog: Catalog; disabled: boolean; onChange: (c: Catalog) => void }) {
  const [dialog, setDialog] = useState<"changes" | "discard" | null>(null);
  const [busy, setBusy] = useState<"publish" | "discard" | null>(null);
  const [error, setError] = useState("");
  const nameOf = (ids: string[]) => catalog.items.filter((i) => ids.includes(i.id)).map((i) => i.name);

  async function run(kind: "publish" | "discard") {
    setBusy(kind);
    setError("");
    const params = { path: { outletId }, header: webClient };
    const res = await (kind === "publish"
      ? api.POST("/v1/backoffice/outlets/{outletId}/menu/publish", { params })
      : api.DELETE("/v1/backoffice/outlets/{outletId}/menu/draft", { params })
    ).catch(() => null);
    setBusy(null);
    setDialog(null);
    if (res?.data) {
      onChange(res.data);
      if (kind === "publish") showSuccess("Menu di-publish", "Tablet kasir memakai menu baru saat sinkron berikutnya.");
      else showSuccess("Draf dibuang", "Menu kembali seperti yang dipakai tablet kasir.");
    } else if (res?.error?.code === "menu_empty") setError("Menu belum punya item. Tambah minimal satu item dulu.");
    else setError(kind === "publish" ? "Menu belum terkirim. Coba lagi." : "Draf belum dibuang. Coba lagi.");
  }

  if (!catalog.hasDraft) {
    return catalog.publishedAt ? <p className="muted small">Menu di tablet sudah yang terbaru. Terakhir Publish {formatDateTime(catalog.publishedAt)}.</p> : null;
  }
  const publish = (
    <button type="button" className="btn btn-primary" disabled={disabled || busy !== null} onClick={() => void run("publish")}>
      {busy === "publish" ? "Publishing…" : "Publish"}
    </button>
  );
  return (
    <>
      <section className="next-step draft-bar" aria-label="Draf menu">
        <div className="grow">
          <h2>Ada perubahan yang belum di-publish</h2>
          <p>{summary(catalog)}. Tablet kasir masih memakai menu lama.</p>
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
        </div>
        <div className="actions">
          <button type="button" className="btn" onClick={() => setDialog("changes")}>
            View changes
          </button>
          {publish}
        </div>
      </section>
      {dialog === "changes" && (
        <Dialog title="Unpublished changes" onClose={() => setDialog(null)}>
          <div className="form">
            <Names title="Item baru" names={nameOf(catalog.changes.addedItems)} />
            <Names title="Item diubah" names={nameOf(catalog.changes.updatedItems)} />
            <Names title="Item dihapus" names={catalog.changes.removedItems} />
            {catalog.changes.structure && <p>Kategori, urutan, atau kategori sebuah item berubah.</p>}
            {catalog.changes.modifierGroups && <p>Grup Tambahan berubah.</p>}
            <div className="actions">
              {publish}
              <button type="button" className="btn btn-danger" disabled={disabled || busy !== null} onClick={() => setDialog("discard")}>
                Discard draft
              </button>
            </div>
          </div>
        </Dialog>
      )}
      {dialog === "discard" && (
        <Dialog key="discard" title="Discard draft?" onClose={() => setDialog(null)}>
          <div className="form">
            <p>
              {catalog.publishedAt || catalog.items.length > catalog.changes.addedItems.length
                ? "Semua perubahan yang belum di-publish dibuang. Menu kembali seperti yang dipakai tablet kasir sekarang."
                : "Menu ini belum pernah di-publish, jadi semua isinya ikut terbuang dan menu kembali kosong."}
            </p>
            <div className="actions">
              <button type="button" className="btn btn-danger" disabled={busy !== null} onClick={() => void run("discard")}>
                Yes, discard
              </button>
              <button type="button" className="btn" onClick={() => setDialog(null)}>
                Cancel
              </button>
            </div>
          </div>
        </Dialog>
      )}
    </>
  );
}
