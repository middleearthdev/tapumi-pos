import type { components } from "@tapumi-pos/api-client";
import { formatRupiah } from "@tapumi-pos/ui/format";

// Mirrors the tablet's receipt (android/core/printer: Layout.kt, Renderers.kt); change both together.

type Settings = components["schemas"]["OutletSettingsInput"];
type Rates = Pick<Settings, "taxRateBp" | "taxInclusive" | "serviceRateBp" | "serviceTaxable">;

export type Paper = 58 | 80;
export const papers: Record<Paper, { columns: number; dots: number }> = { 58: { columns: 32, dots: 384 }, 80: { columns: 48, dots: 576 } };
export type ReceiptLine = { text: string; center?: boolean; bold?: boolean; large?: boolean };

// round_half_up(a*b/c) in whole numbers; sample amounts stay far below 2^53
const mulDivRound = (a: number, b: number, c: number) => Math.floor((2 * a * b + c) / (2 * c));

// docs/ORDERS.md → Urutan perhitungan, for orders without a discount.
export function price(lines: { unitPrice: number; qty: number; taxable: boolean; serviceApplies: boolean }[], s: Rates) {
  const sum = (use: (l: (typeof lines)[number]) => boolean) => lines.filter(use).reduce((n, l) => n + l.unitPrice * l.qty, 0);
  const gross = sum(() => true);
  const service = mulDivRound(
    sum((l) => l.serviceApplies),
    s.serviceRateBp,
    10000,
  );
  const taxBase = sum((l) => l.taxable) + (s.serviceTaxable ? service : 0);
  const tax = s.taxInclusive ? taxBase - mulDivRound(taxBase, 10000, 10000 + s.taxRateBp) : mulDivRound(taxBase, s.taxRateBp, 10000);
  return { gross, service, tax, total: gross + service + (s.taxInclusive ? 0 : tax) };
}

export function cashRound(due: number, unit: number, mode: Settings["cashRoundingMode"]): number {
  if (unit <= 0 || mode === "none" || due <= 0) return due;
  const r = (mode === "down" ? Math.floor(due / unit) : mulDivRound(due, 1, unit)) * unit;
  return r === 0 ? due : r;
}

const replacements: Record<string, string> = {
  "‘": "'", "’": "'", "“": '"', "”": '"', "–": "-", "—": "-", "…": "...", "×": "x", "•": "*", "·": "-", "\u00a0": " ", ß: "ss", æ: "ae", ø: "o",
};

// The printer knows ASCII only: accents are dropped and emoji disappear.
export function clean(s: string): string {
  return Array.from(s.normalize("NFD"), (c) => (c >= " " && c <= "~" ? c : c === "\n" || c === "\t" ? " " : (replacements[c] ?? "")))
    .join("")
    .replace(/ {2,}/g, " ")
    .trim();
}

export function wrap(s: string, width: number): string[] {
  const lines: string[] = [];
  let cur = "";
  for (let word of s.split(" ")) {
    while (word.length > width) {
      if (cur) lines.push(cur);
      cur = "";
      lines.push(word.slice(0, width));
      word = word.slice(width);
    }
    if (!word) continue;
    if (!cur) cur = word;
    else if (cur.length + 1 + word.length <= width) cur += ` ${word}`;
    else {
      lines.push(cur);
      cur = word;
    }
  }
  if (cur || lines.length === 0) lines.push(cur);
  return lines;
}

const rate = (bp: number) => `${(bp / 100).toLocaleString("id-ID", { maximumFractionDigits: 2 })}%`;
const orderTypes = { dine_in: "Makan di tempat", take_away: "Dibawa pulang" };
const methods = { cash: "Tunai", qris_static: "QRIS", card_debit: "Debit", card_credit: "Kredit", transfer: "Transfer" };

const sample = [
  { qty: 2, name: "Es Kopi Susu", variant: "Large", modifiers: [{ name: "Less sugar", price: 0 }, { name: "Extra shot", price: 5000 }], price: 22000 },
  { qty: 1, name: "Roti Bakar Cokelat Keju", variant: "", modifiers: [], price: 19500 },
];

// A sample sale printed with the settings being edited.
export function sampleReceipt(s: Settings, paper: Paper, at: Date): ReceiptLine[] {
  const width = papers[paper].columns;
  const layout = s.receiptItemLayout ?? "compact";
  const out: ReceiptLine[] = [];
  const text = (v: string, style: Omit<ReceiptLine, "text"> = {}, indent = 0) =>
    wrap(clean(v), (style.large ? width / 2 : width) - indent).forEach((l) => out.push({ text: " ".repeat(indent) + l, ...style }));
  // line breaks are kept, several blank lines become one
  const paragraph = (v: string) => {
    if (!v.trim()) return;
    v.trim()
      .split(/\r?\n(?:[ \t]*\r?\n)+/)
      .forEach((block, i) => {
        if (i > 0) out.push({ text: "" });
        block.split(/\r?\n/).forEach((l) => text(l, { center: true }));
      });
  };
  // wrapped text lines up after the lead
  const row = (left: string, right: string, bold = false, lead = "") => {
    const r = clean(right);
    wrap(clean(left), Math.max(width - r.length - 1 - lead.length, 8)).forEach((part, i) => {
      const line = (i === 0 ? lead : " ".repeat(lead.length)) + part;
      out.push({ text: i === 0 ? line + " ".repeat(Math.max(width - line.length - r.length, 1)) + r : line, bold });
    });
  };
  const divider = () => out.push({ text: "-".repeat(width) });

  const parts = Object.fromEntries(
    new Intl.DateTimeFormat("en-GB", { timeZone: s.timezone, year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit" }).formatToParts(at).map((p) => [p.type, p.value]),
  );
  const lines = sample.map((i) => ({ ...i, unitPrice: i.price + i.modifiers.reduce((n, m) => n + m.price, 0), taxable: true, serviceApplies: true }));
  const p = price(lines, s);
  const method = s.paymentMethods.includes("cash") ? "cash" : (s.paymentMethods[0] ?? "cash");
  const due = method === "cash" ? cashRound(p.total, s.cashRoundingUnit, s.cashRoundingMode) : p.total;

  text(s.name, { center: true, bold: true });
  paragraph(s.address);
  if (s.taxNumber.trim()) text(`NPWPD ${s.taxNumber}`, { center: true });
  paragraph(s.receiptHeader);
  divider();
  row("No", `A1-${parts.year.slice(2)}${parts.month}${parts.day}-007`);
  row("Waktu", `${parts.day}/${parts.month}/${parts.year} ${parts.hour}:${parts.minute}`);
  row("Kasir", "Rani");
  row("Pesanan", orderTypes[s.orderTypes[0] ?? "take_away"]);
  if (s.orderName !== "off") row("Nama", "Budi");
  if (s.counterPreset === "kitchen") text("#7", { center: true, bold: true, large: true });
  divider();
  for (const l of lines) {
    const title = l.variant ? `${l.name}, ${l.variant}` : l.name;
    const lead = layout === "detailed" ? "" : `${l.qty}x `;
    const indent = lead.length || 2;
    if (layout === "detailed") text(title);
    else row(title, formatRupiah((layout === "itemized" ? l.price : l.unitPrice) * l.qty), false, lead);
    for (const m of l.modifiers) {
      if (m.price <= 0) text(m.name, {}, indent);
      else if (layout === "itemized") row(m.name, formatRupiah(m.price * l.qty), false, " ".repeat(indent));
      else text(`${m.name} (+${formatRupiah(m.price)})`, {}, indent);
    }
    if (layout === "detailed") row(`${l.qty} x ${formatRupiah(l.unitPrice)}`, formatRupiah(l.unitPrice * l.qty), false, " ".repeat(indent));
  }
  divider();
  row("Subtotal", formatRupiah(p.gross));
  if (p.service > 0) row(`Service ${rate(s.serviceRateBp)}`, formatRupiah(p.service));
  if (p.tax > 0 && !s.taxInclusive) row(`${s.taxLabel} ${rate(s.taxRateBp)}`, formatRupiah(p.tax));
  if (due !== p.total) row("Pembulatan", formatRupiah(due - p.total));
  row("TOTAL", formatRupiah(due), true);
  if (p.tax > 0 && s.taxInclusive) row(`Termasuk ${s.taxLabel} ${rate(s.taxRateBp)}`, formatRupiah(p.tax));
  divider();
  const paid = method === "cash" ? Math.ceil(due / 50000) * 50000 : due;
  row(methods[method], formatRupiah(paid));
  if (paid > due) row("Kembali", formatRupiah(paid - due), true);
  divider();
  paragraph(s.receiptFooter);
  text("Powered by Tapumi", { center: true });
  return out;
}

const LOGO_WIDTH_PERCENT = 60;
const LOGO_MAX_HEIGHT = 160;

// Black and white dots (Floyd-Steinberg) at printer resolution, as LogoLoader.kt and Dither.kt make them.
export function drawLogo(canvas: HTMLCanvasElement, image: HTMLImageElement, paper: Paper) {
  const scale = Math.min((papers[paper].dots * LOGO_WIDTH_PERCENT) / 100 / image.naturalWidth, LOGO_MAX_HEIGHT / image.naturalHeight);
  const w = Math.max(1, Math.floor(image.naturalWidth * scale));
  const h = Math.max(1, Math.floor(image.naturalHeight * scale));
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext("2d");
  if (!ctx) return;
  ctx.fillStyle = "#fff";
  ctx.fillRect(0, 0, w, h);
  ctx.drawImage(image, 0, 0, w, h);
  const px = ctx.getImageData(0, 0, w, h);
  const v = Int32Array.from({ length: w * h }, (_, i) => Math.trunc((px.data[i * 4] * 299 + px.data[i * 4 + 1] * 587 + px.data[i * 4 + 2] * 114) / 1000));
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const i = y * w + x;
      const dot = v[i] < 128 ? 0 : 255;
      const error = v[i] - dot;
      if (x + 1 < w) v[i + 1] += Math.trunc((error * 7) / 16);
      if (y + 1 < h) {
        if (x > 0) v[i + w - 1] += Math.trunc((error * 3) / 16);
        v[i + w] += Math.trunc((error * 5) / 16);
        if (x + 1 < w) v[i + w + 1] += Math.trunc(error / 16);
      }
      px.data[i * 4] = px.data[i * 4 + 1] = px.data[i * 4 + 2] = dot;
    }
  }
  ctx.putImageData(px, 0, 0);
}
