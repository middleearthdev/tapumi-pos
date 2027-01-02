"use client";

import { useEffect, useRef, useSyncExternalStore } from "react";
import { Icon } from "./Icon";

type Success = { id: number; title: string; text?: string };

const CLOSE_AFTER_MS = 3000;
let current: Success | null = null;
let nextId = 0;
const listeners = new Set<() => void>();

function set(value: Success | null) {
  current = value;
  listeners.forEach((l) => l());
}

function subscribe(l: () => void) {
  listeners.add(l);
  return () => {
    listeners.delete(l);
  };
}

// Call after the server confirmed a save; SuccessHost in the layout shows it.
export function showSuccess(title: string, text?: string) {
  set({ id: ++nextId, title, text });
}

function SuccessDialog({ success }: { success: Success }) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const d = ref.current;
    if (!d) return;
    if (!d.open) d.showModal();
    const t = setTimeout(() => set(null), CLOSE_AFTER_MS);
    return () => {
      clearTimeout(t);
      d.close();
    };
  }, []);
  return (
    // a StrictMode remount reopens the dialog before its close event lands, so an open dialog is not a real close
    <dialog
      ref={ref}
      className="dialog success-dialog"
      aria-labelledby="success-title"
      onClose={() => ref.current && !ref.current.open && set(null)}
      onClick={(e) => e.target === ref.current && set(null)}
    >
      <div className="success-body">
        <span className="success-icon">
          <Icon name="tick" size={30} />
        </span>
        <h2 id="success-title">{success.title}</h2>
        {success.text && <p className="muted">{success.text}</p>}
        <button type="button" className="btn btn-primary" onClick={() => set(null)}>
          OK
        </button>
      </div>
    </dialog>
  );
}

export function SuccessHost() {
  const success = useSyncExternalStore(
    subscribe,
    () => current,
    () => null,
  );
  return success && <SuccessDialog key={success.id} success={success} />;
}
