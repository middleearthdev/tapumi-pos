import { cashierSheet } from "@/lib/guide";

export const dynamic = "force-static";

export function GET() {
  return new Response(cashierSheet(), { headers: { "Content-Type": "text/html; charset=utf-8" } });
}
