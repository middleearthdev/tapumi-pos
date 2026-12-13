"use client";

import { createContext, useContext, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import type { components } from "@tapumi-pos/api-client";
import { api } from "@/lib/api";

export type OwnerSession = components["schemas"]["OwnerSession"];

const SessionContext = createContext<OwnerSession | null>(null);

// Every write with the session cookie carries this header (CSRF guard, docs/AUTH.md).
export const webClient = { "X-Pos-Client": "web" } as const;

export function useSession(): OwnerSession {
  const s = useContext(SessionContext);
  if (!s) throw new Error("useSession outside SessionGate");
  return s;
}

export function SessionGate({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const [session, setSession] = useState<OwnerSession | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let active = true;
    api
      .GET("/v1/auth/session")
      .then(({ data, response }) => {
        if (!active) return;
        if (data) setSession(data);
        else if (response.status === 401) router.replace("/login/");
        else setFailed(true);
      })
      .catch(() => active && setFailed(true));
    return () => {
      active = false;
    };
  }, [router]);

  if (failed) return <p className="page muted">Server tidak bisa dihubungi. Muat ulang halaman sebentar lagi.</p>;
  if (!session) return <p className="page muted">Memuat…</p>;
  return <SessionContext.Provider value={session}>{children}</SessionContext.Provider>;
}
