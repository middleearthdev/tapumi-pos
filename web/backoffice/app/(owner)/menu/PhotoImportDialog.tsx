"use client";

import Image from "next/image";
import { useEffect, useState } from "react";
import { Icon } from "@tapumi-pos/ui/Icon";
import { Dialog } from "@tapumi-pos/ui";
import { MAX_PHOTOS, type PhotoImport } from "./usePhotoImport";

const hints = ["Mencari nama item…", "Membaca harga dan Varian…", "Mengelompokkan kategori…", "Merapikan hasil…"];

function Progress({ startedAt }: { startedAt?: number }) {
  const [now, setNow] = useState(startedAt ?? 0);
  useEffect(() => {
    const t = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(t);
  }, []);
  const seconds = startedAt ? Math.max(0, Math.floor((now - startedAt) / 1000)) : 0;
  return (
    <div className="import-state" role="status">
      <span className="spinner" aria-hidden="true" />
      <h3>{startedAt ? "Membaca menu" : "Mengirim foto"}</h3>
      <p className="muted">{startedAt ? hints[Math.floor(seconds / 4) % hints.length] : "Jangan tutup halaman ini dulu."}</p>
      {startedAt && <p className="muted small">Biasanya kurang dari 1 menit. Jendela ini boleh ditutup, hasilnya tetap masuk ke draf.</p>}
    </div>
  );
}

export function PhotoImportDialog({ imp, onClose }: { imp: PhotoImport; onClose: () => void }) {
  const [over, setOver] = useState(false);
  const [notice, setNotice] = useState("");
  const { run, photos } = imp;
  const full = photos.length >= MAX_PHOTOS;

  function add(list: FileList | null) {
    const files = Array.from(list ?? []).filter((f) => f.type.startsWith("image/") || /\.hei[cf]$/i.test(f.name));
    setNotice(files.length > MAX_PHOTOS - photos.length ? `Maksimal ${MAX_PHOTOS} foto, sisanya tidak dipakai.` : "");
    imp.add(files);
  }
  const pick = (e: React.ChangeEvent<HTMLInputElement>) => {
    add(e.target.files);
    e.target.value = "";
  };

  let body: React.ReactNode;
  if (run.stage === "upload" || run.stage === "read") {
    body = <Progress key={run.stage} startedAt={run.stage === "read" ? run.startedAt : undefined} />;
  } else if (run.stage === "done") {
    const { itemCount, droppedCount, skippedCount } = run.result;
    body = (
      <div className="import-state">
        <Image src="/mascot/tapumi-boba.png" alt="" width={96} height={96} />
        <h3>{itemCount > 0 ? `${itemCount} item masuk ke draf` : "Tidak ada item baru"}</h3>
        <p className="muted">
          {itemCount > 0 ? "Item baru ditandai Baru. Periksa nama dan harganya, lalu pilih Publish." : "Semua item yang terbaca sudah ada di menu."}
        </p>
        {itemCount > 0 && skippedCount > 0 && <p className="muted small">{skippedCount} item dilewati karena sudah ada di menu.</p>}
        {droppedCount > 0 && <p className="note">{droppedCount} item dilewati karena nama atau harganya tidak terbaca. Tambahkan manual bila perlu.</p>}
        <button type="button" className="btn btn-primary" onClick={onClose}>
          View draft
        </button>
      </div>
    );
  } else {
    body = (
      <div className="stack">
        {run.stage === "error" && (
          <p className="error" role="alert">
            {run.message}
          </p>
        )}
        <label
          className="dropzone"
          data-over={over || undefined}
          aria-disabled={full}
          onDragOver={(e) => {
            e.preventDefault();
            setOver(true);
          }}
          onDragLeave={() => setOver(false)}
          onDrop={(e) => {
            e.preventDefault();
            setOver(false);
            add(e.dataTransfer.files);
          }}
        >
          <Icon name="upload" size={28} />
          <b>{photos.length > 0 ? "Tambah foto lain" : "Pilih atau tarik foto menu ke sini"}</b>
          <span className="muted small">Sampai {MAX_PHOTOS} foto, satu halaman per foto.</span>
          <input className="sr" type="file" accept="image/*,.heic,.heif" multiple disabled={full} onChange={pick} />
        </label>
        <label className="btn take-photo" aria-disabled={full}>
          Take photo
          <input className="sr" type="file" accept="image/*" capture="environment" disabled={full} onChange={pick} />
        </label>
        {notice && <p className="muted small">{notice}</p>}
        {photos.length > 0 && (
          <ul className="import-thumbs">
            {photos.map((p, i) => (
              <li key={p.url}>
                {/* eslint-disable-next-line @next/next/no-img-element -- local preview of a picked file */}
                <img src={p.url} alt={`Foto ${i + 1}`} />
                <button type="button" aria-label={`Hapus foto ${i + 1}`} onClick={() => imp.remove(p)}>
                  <Icon name="x" size={14} />
                </button>
              </li>
            ))}
          </ul>
        )}
        <p className="muted small">
          Hasil paling bagus dari foto lurus, terang, dan tidak terpotong. Foto dibaca oleh layanan AI, lalu dihapus dari server kami. Tambahan seperti topping tidak ikut dibaca.
        </p>
        <div className="actions">
          <button type="button" className="btn btn-primary" disabled={photos.length === 0} onClick={() => void imp.start()}>
            {run.stage === "error" ? "Try again" : photos.length > 1 ? `Read ${photos.length} photos` : "Read menu"}
          </button>
          <button type="button" className="btn" onClick={onClose}>
            Cancel
          </button>
        </div>
      </div>
    );
  }
  return (
    <Dialog title="Import from photo" onClose={onClose}>
      {body}
    </Dialog>
  );
}
