// Money is whole rupiah everywhere (CLAUDE.md rule 1); these only format and parse text.
export function formatRupiah(value: number): string {
  return (value < 0 ? "-Rp" : "Rp") + Math.abs(value).toLocaleString("id-ID", { maximumFractionDigits: 0 });
}

// Keeps digits only, so "Rp 18.000" and "18000" both become 18000.
export function parseRupiah(text: string): number {
  const digits = text.replace(/\D/g, "");
  return digits === "" ? 0 : Number(digits);
}

export function parseFieldErrors(detail?: string): Record<string, string> {
  const out: Record<string, string> = {};
  for (const line of (detail ?? "").split("\n")) {
    const i = line.indexOf(": ");
    if (i > 0) out[line.slice(0, i)] = line.slice(i + 2);
  }
  return out;
}

export function formatDateTime(iso?: string, timeZone?: string): string {
  if (!iso) return "–";
  return new Date(iso).toLocaleString("id-ID", { dateStyle: "medium", timeStyle: "short", timeZone });
}
