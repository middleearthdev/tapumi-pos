import { createApiClient } from "@tapumi-pos/api-client";
import { parseFieldErrors } from "@tapumi-pos/ui/format";

// Same-origin /v1 keeps the admin session cookie first-party in dev (rewrite) and production (Caddy).
export const api = createApiClient("", { credentials: "include" });

// Every write with the session cookie carries this header (CSRF guard, docs/AUTH.md).
export const header = { header: { "X-Pos-Client": "web" } } as const;

// Field errors of a refused save; conflicts land on `field`, anything else under "form".
export function saveErrors(error: { code?: string; detail?: string } | undefined, field = "form"): Record<string, string> {
  if (error?.code === "validation_failed") return parseFieldErrors(error.detail);
  if (error?.code === "owner_email_taken" || error?.code === "admin_exists") return { [field]: error.detail ?? "Email sudah dipakai." };
  return { form: "Belum tersimpan. Coba lagi." };
}
