"use client";

import { useState } from "react";
import { Dialog } from "@tapumi-pos/ui";

export type Values = Record<string, string>;
export type Field = {
  name: string;
  label: string;
  help?: string;
  type?: "text" | "email" | "tel" | "timezone";
  max?: number;
  value?: string;
  optional?: boolean;
  // shown only while this holds, e.g. a reason once the email changed
  when?: (values: Values) => boolean;
};

export const reasonField: Field = { name: "reason", label: "Reason", max: 300, help: "Tercatat di Audit Log dan tidak bisa dihapus. Jangan tulis data pribadi." };

const zones = { "Asia/Jakarta": "WIB (Jakarta)", "Asia/Makassar": "WITA (Makassar)", "Asia/Jayapura": "WIT (Jayapura)" };
export type Zone = keyof typeof zones;
export const zoneShort: Record<Zone, string> = { "Asia/Jakarta": "WIB", "Asia/Makassar": "WITA", "Asia/Jayapura": "WIT" };

// Dialog with plain fields; onSave returns field errors, or null once saved.
export function FormDialog({
  title,
  note,
  save = "Save",
  danger = false,
  fields,
  onSave,
  onClose,
}: {
  title: string;
  note?: string;
  save?: string;
  danger?: boolean;
  fields: Field[];
  onSave: (values: Values) => Promise<Record<string, string> | null>;
  onClose: () => void;
}) {
  const [values, setValues] = useState(() => Object.fromEntries(fields.map((f) => [f.name, f.value ?? (f.type === "timezone" ? "Asia/Jakarta" : "")])));
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    const failed = await onSave(values).catch(() => ({ form: "Server tidak bisa dihubungi. Coba lagi." }));
    setBusy(false);
    if (failed) setErrors(failed);
  }

  return (
    <Dialog title={title} onClose={onClose}>
      <form className="form" onSubmit={submit}>
        {note && <p className="muted">{note}</p>}
        {fields.filter((f) => !f.when || f.when(values)).map((f) => {
          const change = (e: { target: { value: string } }) => setValues({ ...values, [f.name]: e.target.value });
          return (
            <label key={f.name} className="field">
              <span>{f.label}</span>
              {f.type === "timezone" ? (
                <select value={values[f.name]} onChange={change}>
                  {Object.entries(zones).map(([id, label]) => (
                    <option key={id} value={id}>
                      {label}
                    </option>
                  ))}
                </select>
              ) : (
                <input type={f.type ?? "text"} value={values[f.name]} maxLength={f.max} onChange={change} required={!f.optional} />
              )}
              {f.help && <small className="muted">{f.help}</small>}
              {errors[f.name] && <small className="error">{errors[f.name]}</small>}
            </label>
          );
        })}
        {errors.form && (
          <p className="error" role="alert">
            {errors.form}
          </p>
        )}
        <div className="actions">
          <button type="submit" className={danger ? "btn btn-danger" : "btn btn-primary"} disabled={busy}>
            {save}
          </button>
          <button type="button" className="btn" onClick={onClose}>
            Cancel
          </button>
        </div>
      </form>
    </Dialog>
  );
}
