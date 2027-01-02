"use client";

import { useEffect, useRef, useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { api } from "@/lib/api";
import { toBase64 } from "@/lib/image";
import { webClient } from "@/lib/session";

export const MAX_PHOTOS = 5;
const MAX_SIDE = 2048;
const MAX_BYTES = 2 * 1024 * 1024;

export type Photo = { file: File; url: string };
export type ImportRun =
  | { stage: "idle" }
  | { stage: "upload" }
  | { stage: "read"; startedAt: number }
  | { stage: "done"; result: components["schemas"]["MenuImport"] }
  | { stage: "error"; message: string };

class ImportError extends Error {}

// iPhone photos passed on through chat often keep HEIC bytes behind a .jpg name, so the bytes decide.
async function isHeic(file: File): Promise<boolean> {
  if (/^image\/hei[cf]$/i.test(file.type) || /\.hei[cf]$/i.test(file.name)) return true;
  const head = new TextDecoder("latin1").decode(await file.slice(4, 12).arrayBuffer());
  return /^ftyp(heic|heix|hevc|heim|heis|mif1|msf1)$/.test(head);
}

// Always redrawn as JPEG: the server takes nothing else, and it drops the location stored in phone photos.
async function prepare(file: File): Promise<string> {
  const bitmap = await createImageBitmap(file).catch(async () => {
    throw new ImportError((await isHeic(file)) ? "Browser ini belum bisa membaca foto HEIC. Ubah ke JPG dulu, atau upload dari Safari." : "Foto tidak bisa dibaca. Pakai JPG, PNG, atau WebP.");
  });
  const scale = Math.min(1, MAX_SIDE / Math.max(bitmap.width, bitmap.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.max(1, Math.round(bitmap.width * scale));
  canvas.height = Math.max(1, Math.round(bitmap.height * scale));
  const ctx = canvas.getContext("2d");
  if (!ctx) throw new Error("canvas");
  ctx.fillStyle = "#fff";
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
  bitmap.close();
  for (const quality of [0.85, 0.7, 0.5]) {
    const blob = await new Promise<Blob | null>((done) => canvas.toBlob(done, "image/jpeg", quality));
    if (blob && blob.size <= MAX_BYTES) return toBase64(blob);
  }
  throw new ImportError("Ukuran foto terlalu besar. Coba foto lain.");
}

function startError(error?: components["schemas"]["Problem"]): string {
  if (error?.code === "rate_limited") return "Sudah terlalu banyak import dalam satu jam terakhir. Coba lagi nanti.";
  if (error?.code === "validation_failed") return "Foto tidak bisa dibaca. Coba foto lain.";
  return "Foto belum terkirim. Cek internet, lalu Try again.";
}

// Lives in the page, so an import keeps running and reports back after its dialog is closed.
export function usePhotoImport(outletId: string | undefined, onDone: () => void) {
  const [run, setRun] = useState<ImportRun>({ stage: "idle" });
  const [photos, setPhotos] = useState<Photo[]>([]);
  const alive = useRef(true);
  const urls = useRef<string[]>([]);
  useEffect(() => {
    alive.current = true;
    const made = urls.current;
    return () => {
      alive.current = false;
      made.forEach((u) => URL.revokeObjectURL(u));
    };
  }, []);

  function add(files: File[]) {
    const next = files.slice(0, Math.max(0, MAX_PHOTOS - photos.length)).map((file) => ({ file, url: URL.createObjectURL(file) }));
    urls.current.push(...next.map((p) => p.url));
    setPhotos([...photos, ...next]);
  }

  async function start() {
    if (!outletId) return;
    setRun({ stage: "upload" });
    try {
      const data: string[] = [];
      for (const p of photos) data.push(await prepare(p.file));
      const sent = await api.POST("/v1/backoffice/outlets/{outletId}/menu-imports", { params: { path: { outletId }, header: webClient }, body: { photos: data } });
      if (!sent.data) throw new ImportError(startError(sent.error));
      let job = sent.data;
      setRun({ stage: "read", startedAt: Date.now() });
      // the server gives up after three attempts, so this only bounds a worker that is down
      for (let i = 0; i < 150 && (job.status === "pending" || job.status === "processing"); i++) {
        await new Promise((r) => setTimeout(r, 2000));
        if (!alive.current) return;
        const polled = await api.GET("/v1/backoffice/outlets/{outletId}/menu-imports/{importId}", { params: { path: { outletId, importId: job.id } } }).catch(() => null);
        if (polled?.data) job = polled.data;
      }
      if (job.status === "failed") throw new ImportError(job.error ?? "Foto belum bisa dibaca. Coba foto yang lebih jelas.");
      if (job.status !== "succeeded") throw new ImportError("Membaca menu lebih lama dari biasanya. Hasilnya masuk ke draf kalau sudah selesai, jadi cek lagi nanti.");
      setPhotos([]);
      setRun({ stage: "done", result: job });
      onDone();
    } catch (e) {
      if (alive.current) setRun({ stage: "error", message: e instanceof ImportError ? e.message : startError() });
    }
  }

  return {
    run,
    photos,
    add,
    remove: (p: Photo) => setPhotos(photos.filter((x) => x !== p)),
    start,
    busy: run.stage === "upload" || run.stage === "read",
    reset: () => setRun({ stage: "idle" }),
  };
}

export type PhotoImport = ReturnType<typeof usePhotoImport>;
