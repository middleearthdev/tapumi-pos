import { createApiClient } from "@tapumi-pos/api-client";

// Same-origin /v1 keeps the owner session cookie first-party in dev (rewrite) and production (Caddy).
export const api = createApiClient("", { credentials: "include" });
