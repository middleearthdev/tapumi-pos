import type { components } from "@tapumi-pos/api-client";

export type AuditEntry = components["schemas"]["AdminAuditEntry"];

const actions: Record<string, string> = {
  "merchant.created": "Mendaftarkan merchant",
  "merchant.renamed": "Mengganti nama merchant",
  "merchant.deactivated": "Menonaktifkan merchant",
  "merchant.activated": "Mengaktifkan merchant",
  "owner.updated": "Mengganti data owner",
  "outlet.created": "Menambah outlet",
  "admin.added": "Menambah admin",
  "admin.deactivated": "Menonaktifkan admin",
  "admin.activated": "Mengaktifkan admin",
};

export function auditText(e: AuditEntry): string {
  return (actions[e.action] ?? e.action) + (e.targetAdminName ? ` ${e.targetAdminName}` : "");
}
