"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { useOutletImage } from "@/components/OutletImage";
import type { Outlet } from "@/lib/outlets";
import { drawLogo, papers, sampleReceipt, type Paper } from "@/lib/receipt";

function Logo({ src, paper }: { src: string; paper: Paper }) {
  const ref = useRef<HTMLCanvasElement>(null);
  useEffect(() => {
    let active = true;
    const image = new Image();
    image.onload = () => {
      const canvas = ref.current;
      if (!active || !canvas) return;
      drawLogo(canvas, image, paper);
      canvas.style.width = `${(canvas.width / papers[paper].dots) * 100}%`;
    };
    image.src = src;
    return () => {
      active = false;
    };
  }, [src, paper]);
  return <canvas ref={ref} className="receipt-logo" width={1} height={1} role="img" aria-label="Logo struk" />;
}

// Follows the form as it is typed, so the owner sees the paper before saving.
export function ReceiptPreview({ outlet, form }: { outlet: Outlet; form: components["schemas"]["OutletSettingsInput"] }) {
  const [paper, setPaper] = useState<Paper>(58);
  const [at] = useState(() => new Date());
  const logo = useOutletImage(outlet.id, "logo", outlet.logoImageHash ?? "");
  const lines = useMemo(() => sampleReceipt(form, paper, at), [form, paper, at]);
  return (
    <div className="receipt-preview" role="group" aria-label="Preview struk">
      <div className="receipt-preview-head">
        <h3>Preview</h3>
        {([58, 80] as const).map((p) => (
          <button key={p} type="button" className="chip-btn" aria-pressed={p === paper} onClick={() => setPaper(p)}>
            {p} mm
          </button>
        ))}
      </div>
      <div className="receipt-desk">
        <div className="receipt-paper" style={{ width: `calc(${papers[paper].columns}ch + 28px)` }}>
          {logo && <Logo src={logo} paper={paper} />}
          {lines.map((l, i) => (
            <div key={i} className="receipt-line" data-center={l.center} data-bold={l.bold} data-large={l.large}>
              {l.text}
            </div>
          ))}
        </div>
      </div>
      <small className="muted">Contoh pesanan dengan pengaturan di halaman ini, termasuk yang belum disimpan. Lebar kertas dipilih di tablet.</small>
    </div>
  );
}
