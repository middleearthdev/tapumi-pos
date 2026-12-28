import "server-only";
import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { Marked } from "marked";

// docs/guide is the only source; /help is rendered from it at build time.
const dir = path.join(process.cwd(), "..", "..", "docs", "guide");

export const guides = [
  { slug: "owner", file: "OWNER.md", title: "Panduan owner", summary: "Atur outlet, menu, staf, tablet, dan printer, lalu baca laporan.", icon: "store" },
  { slug: "kasir", file: "KASIR.md", title: "Panduan kasir", summary: "Dari buka shift, jualan, dan terima bayar sampai tutup shift.", icon: "device" },
  { slug: "manajer", file: "MANAJER.md", title: "Panduan manajer", summary: "Persetujuan PIN, void, refund, dan koreksi shift.", icon: "shield" },
  { slug: "fitur", file: "FITUR.md", title: "Daftar fitur", summary: "Apa yang sudah bisa dan yang belum.", icon: "check-circle" },
] as const;

export type Guide = (typeof guides)[number];
export type Heading = { id: string; text: string };

const read = (file: string) => readFileSync(path.join(dir, file), "utf8");

// Same ids as GitHub, so links like #1-masuk work in both places.
const headingId = (text: string) =>
  text
    .toLowerCase()
    .replace(/[^\p{L}\p{N}\s-]/gu, "")
    .trim()
    .replace(/\s/g, "-");

const plain = (html: string) => html.replace(/<[^>]+>/g, "").replace(/&amp;/g, "&");

function href(target: string): string {
  const [file, hash] = target.split("#");
  const guide = guides.find((g) => g.file === file);
  if (guide) return `/help/${guide.slug}/${hash ? `#${hash}` : ""}`;
  if (file === "README.md") return "/help/";
  if (file && !/^https?:/.test(file)) throw new Error(`docs/guide links to ${target}, which /help does not serve`);
  return target;
}

export function renderGuide(guide: Guide): { html: string; headings: Heading[] } {
  const headings: Heading[] = [];
  const files = new Set(imageFiles());
  const marked = new Marked({
    renderer: {
      heading({ tokens, depth }) {
        const text = this.parser.parseInline(tokens);
        const id = headingId(plain(text));
        if (depth === 2) headings.push({ id, text: plain(text) });
        return `<h${depth} id="${id}">${text}</h${depth}>\n`;
      },
      link({ href: target, tokens }) {
        return `<a href="${href(target)}">${this.parser.parseInline(tokens)}</a>`;
      },
      image({ href: src, text }) {
        const file = src.replace(/^images\//, "");
        if (!files.has(file)) throw new Error(`docs/guide/${guide.file} shows ${src}, which does not exist`);
        return `<a class="help-shot" href="/help/images/${file}" target="_blank" rel="noopener"><img src="/help/images/${file}" alt="${text}" loading="lazy"></a>`;
      },
      table(token) {
        const row = (cells: typeof token.header, tag: string) =>
          `<tr>${cells.map((c) => `<${tag}>${this.parser.parseInline(c.tokens)}</${tag}>`).join("")}</tr>`;
        return `<div class="help-table"><table><thead>${row(token.header, "th")}</thead><tbody>${token.rows.map((r) => row(r, "td")).join("")}</tbody></table></div>\n`;
      },
    },
  });
  // the page draws its own title
  const html = marked.parse(read(guide.file).replace(/^# .*\n/, ""), { async: false });
  return { html, headings };
}

export const imageFiles = () => readdirSync(path.join(dir, "images")).filter((f) => f.endsWith(".webp"));
export const readImage = (file: string) => readFileSync(path.join(dir, "images", file));
export const cashierSheet = () => read("lembar-kasir.html");
