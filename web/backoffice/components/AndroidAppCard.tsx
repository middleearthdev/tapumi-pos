"use client";

import { useEffect, useState } from "react";
import QRCode from "qrcode";
import { Icon } from "@tapumi-pos/ui/Icon";

// Download page of the register app; set at build time, the card stays hidden until there is one.
const appUrl = process.env.NEXT_PUBLIC_ANDROID_APP_URL;

export function AndroidAppCard({ text }: { text: string }) {
  const [qr, setQr] = useState("");
  const [copied, setCopied] = useState(false);
  useEffect(() => {
    if (appUrl) void QRCode.toDataURL(appUrl, { margin: 1, width: 440 }).then(setQr);
  }, []);
  if (!appUrl) return null;
  const url = appUrl;

  async function copy() {
    await navigator.clipboard.writeText(url);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  }

  return (
    <section className="card">
      <div className="card-head">
        <h2>Tapumi POS for Android</h2>
      </div>
      <div className="qr app-card">
        {/* eslint-disable-next-line @next/next/no-img-element -- data URL from the qrcode library */}
        {qr && <img src={qr} alt="QR tautan aplikasi Tapumi POS" />}
        <div className="stack">
          <p>{text}</p>
          <p className="muted">Scan QR dengan tablet Android, atau kirim tautannya.</p>
          <div className="actions">
            <code>{url.replace(/^https?:\/\//, "")}</code>
            <button type="button" className="btn" onClick={() => void copy()}>
              <Icon name={copied ? "tick" : "copy"} size={18} /> {copied ? "Copied" : "Copy link"}
            </button>
          </div>
        </div>
      </div>
    </section>
  );
}
