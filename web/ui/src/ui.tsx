"use client";

import Image from "next/image";
import { useEffect, useRef, useState } from "react";
import { Icon, type IconName } from "./Icon";

type Tone = "brand" | "blue" | "green" | "orange" | "red" | "grey";

export function PageHeader({ title, badge, sub, actions }: { title: string; badge?: React.ReactNode; sub?: React.ReactNode; actions?: React.ReactNode }) {
  return (
    <header className="page-head">
      <div>
        <div className="page-title">
          <h1>{title}</h1>
          {badge}
        </div>
        {sub && <p className="muted">{sub}</p>}
      </div>
      {actions && <div className="actions">{actions}</div>}
    </header>
  );
}

export function Badge({ tone = "brand", children }: { tone?: Tone; children: React.ReactNode }) {
  return <span className={`badge badge-${tone}`}>{children}</span>;
}

export function Tabs<T extends string>({ label, tabs, value, onChange }: { label: string; tabs: readonly { id: T; label: string }[]; value: T; onChange: (id: T) => void }) {
  return (
    <nav className="tabs" aria-label={label}>
      {tabs.map((t) => (
        <button key={t.id} type="button" className="tab" aria-pressed={t.id === value} onClick={() => onChange(t.id)}>
          {t.label}
        </button>
      ))}
    </nav>
  );
}

export function Kpi({ icon, tone, label, value, children }: { icon: IconName; tone: Tone; label: string; value: string; children?: React.ReactNode }) {
  return (
    <div className="card kpi">
      <span className={`kpi-icon badge-${tone}`}>
        <Icon name={icon} size={22} />
      </span>
      <div>
        <div className="kpi-label">{label}</div>
        <div className="kpi-value">{value}</div>
        {children}
      </div>
    </div>
  );
}

export function Loading({ children }: { children: React.ReactNode }) {
  return (
    <p className="state" aria-busy="true">
      {children}
    </p>
  );
}

export function Empty({ mascot, children }: { mascot?: "boba" | "laptop" | "wave"; children: React.ReactNode }) {
  return (
    <div className="state">
      {mascot && <Image src={`/mascot/tapumi-${mascot}.png`} alt="" width={96} height={96} />}
      <span>{children}</span>
    </div>
  );
}

export function Initials({ name }: { name: string }) {
  const text = name
    .split(/\s+/)
    .slice(0, 2)
    .map((w) => w.charAt(0).toUpperCase())
    .join("");
  return (
    <span className="avatar" aria-hidden="true">
      {text}
    </span>
  );
}

// Mount to open, unmount to close; the native <dialog> gives focus trapping and Escape.
export function Dialog({ title, onClose, drawer = false, children }: { title: string; onClose: () => void; drawer?: boolean; children: React.ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const d = ref.current;
    if (!d) return;
    if (!d.open) d.showModal();
    d.querySelector<HTMLElement>(".dialog-body input, .dialog-body select")?.focus();
    return () => d.close();
  }, []);
  return (
    // a StrictMode remount reopens the dialog before its close event lands, so an open dialog is not a real close
    <dialog ref={ref} className={drawer ? "dialog drawer" : "dialog"} aria-label={title} onClose={() => ref.current && !ref.current.open && onClose()}>
      <div className="dialog-head">
        <h2>{title}</h2>
        <button type="button" className="icon-btn" aria-label="Close" onClick={onClose}>
          <Icon name="x" />
        </button>
      </div>
      <div className="dialog-body">{children}</div>
    </dialog>
  );
}

export function Guide({ title, steps, onClose }: { title: string; steps: [string, string][]; onClose: () => void }) {
  return (
    <Dialog title={title} onClose={onClose}>
      <ol className="steps">
        {steps.map(([name, text]) => (
          <li key={name}>
            <strong>{name}</strong>
            <span>{text}</span>
          </li>
        ))}
      </ol>
    </Dialog>
  );
}

export function ConfirmButton({ label, note, onConfirm }: { label: string; note?: string; onConfirm: () => void }) {
  const [asking, setAsking] = useState(false);
  if (!asking)
    return (
      <button type="button" className="btn btn-sm btn-quiet-danger" onClick={() => setAsking(true)}>
        {label}
      </button>
    );
  return (
    <span className="actions">
      {note && <span className="small muted">{note}</span>}
      <button type="button" className="btn btn-sm btn-danger" onClick={onConfirm}>
        Yes, {label.toLowerCase()}
      </button>
      <button type="button" className="btn btn-sm" onClick={() => setAsking(false)}>
        Cancel
      </button>
    </span>
  );
}

export function SwitchRow({ label, help, checked, onChange }: { label: string; help?: string; checked: boolean; onChange: (v: boolean) => void }) {
  return (
    <label className="switch-row">
      <span className="grow">
        <span className="field-label">{label}</span>
        {help && <small className="muted">{help}</small>}
      </span>
      <input type="checkbox" role="switch" className="switch" checked={checked} onChange={(e) => onChange(e.target.checked)} />
    </label>
  );
}

// Brand kit lockup: primary logo on light, white wordmark on dark (../cafely/docs/DESIGN_SYSTEM.md → Logo).
export function BrandLogo({ height = 32, tag = "POS" }: { height?: number; tag?: string }) {
  const width = Math.round((height * 351) / 120);
  return (
    <span className="brand">
      <span className="brand-logo" role="img" aria-label="Tapumi">
        <Image className="brand-logo-light" src="/brand/tapumi-logo.png" alt="" width={width} height={height} priority />
        <Image className="brand-logo-dark" src="/brand/tapumi-logo-white.png" alt="" width={width} height={height} priority />
      </span>
      <span className="brand-tag">{tag}</span>
    </span>
  );
}
