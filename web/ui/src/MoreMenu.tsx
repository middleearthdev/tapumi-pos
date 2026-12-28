"use client";

import { useEffect, useLayoutEffect, useRef, useState, type ReactNode } from "react";
import { Icon } from "./Icon";

export type MoreAction = { label: string; onSelect: () => void; danger?: boolean; disabled?: boolean };

// Small dropdown for row actions; closes on outside click, Escape or after a choice.
export function MoreMenu({ label, actions, trigger }: { label: string; actions: MoreAction[]; trigger?: ReactNode }) {
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);
  const menu = useRef<HTMLDivElement>(null);
  const [place, setPlace] = useState<{ left: boolean; up: boolean }>({ left: false, up: false });
  // anchored to the trigger's right edge and below it; flips before paint when that would leave the screen
  useLayoutEffect(() => {
    if (!open || !ref.current || !menu.current) return;
    const t = ref.current.getBoundingClientRect();
    const m = menu.current.getBoundingClientRect();
    setPlace({ left: t.right - m.width < 8, up: t.bottom + m.height + 12 > window.innerHeight && t.top - m.height - 12 > 0 });
  }, [open]);
  useEffect(() => {
    if (!open) return;
    const onDown = (e: PointerEvent) => {
      if (!ref.current?.contains(e.target as Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOpen(false);
    };
    document.addEventListener("pointerdown", onDown);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("pointerdown", onDown);
      document.removeEventListener("keydown", onKey);
    };
  }, [open]);
  return (
    <div className="more" ref={ref}>
      <button type="button" className={trigger ? "btn" : "icon-btn icon-btn-plain"} aria-label={trigger ? undefined : label} aria-haspopup="menu" aria-expanded={open} onClick={() => setOpen(!open)}>
        {trigger ?? <Icon name="more" size={18} />}
      </button>
      {open && (
        <div className="more-menu" role="menu" ref={menu} data-left={place.left || undefined} data-up={place.up || undefined}>
          {actions.map((a) => (
            <button
              key={a.label}
              type="button"
              role="menuitem"
              className={a.danger ? "more-item more-danger" : "more-item"}
              disabled={a.disabled}
              onClick={() => {
                setOpen(false);
                a.onSelect();
              }}
            >
              {a.label}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
