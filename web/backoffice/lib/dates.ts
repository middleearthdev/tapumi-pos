import type { Outlet } from "@/lib/outlets";

// Dates here are plain YYYY-MM-DD business dates, handled in UTC so the browser's zone never shifts them.
export function addDays(date: string, days: number): string {
  const d = new Date(`${date}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

// The business date right now: local outlet time minus the rollover clock (docs/PRODUCT.md, 04:00 by default).
export function businessToday(outlet: Pick<Outlet, "timezone" | "businessDayStartsAt">, now = new Date()): string {
  const [h, m] = outlet.businessDayStartsAt.split(":").map(Number);
  const shifted = new Date(now.getTime() - (h * 60 + m) * 60_000);
  return new Intl.DateTimeFormat("en-CA", { timeZone: outlet.timezone, year: "numeric", month: "2-digit", day: "2-digit" }).format(shifted);
}

export function formatDate(date: string): string {
  return new Date(`${date}T00:00:00Z`).toLocaleDateString("id-ID", { timeZone: "UTC", weekday: "short", day: "numeric", month: "short", year: "numeric" });
}

export function formatMonth(month: string): string {
  return new Date(`${month}-01T00:00:00Z`).toLocaleDateString("id-ID", { timeZone: "UTC", month: "long", year: "numeric" });
}
