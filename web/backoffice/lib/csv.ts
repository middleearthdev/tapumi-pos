export type Cell = string | number | undefined;

// Money stays a plain number; text that a spreadsheet would run as a formula gets a leading apostrophe.
function cell(v: Cell): string {
  if (v === undefined) return "";
  if (typeof v === "number") return String(v);
  const text = /^[=+\-@\t\r]/.test(v) ? `'${v}` : v;
  return /[",\r\n]/.test(text) ? `"${text.replaceAll('"', '""')}"` : text;
}

export function toCsv(head: string[], rows: Cell[][]): string {
  return [head, ...rows].map((r) => r.map(cell).join(",")).join("\r\n") + "\r\n";
}

// The BOM makes spreadsheets read the file as UTF-8.
export function downloadCsv(filename: string, head: string[], rows: Cell[][]) {
  const url = URL.createObjectURL(new Blob(["\uFEFF" + toCsv(head, rows)], { type: "text/csv;charset=utf-8" }));
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
