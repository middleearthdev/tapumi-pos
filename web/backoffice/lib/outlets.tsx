"use client";

import { useEffect, useState } from "react";
import { useRouter, useSearchParams, usePathname } from "next/navigation";
import type { components } from "@tapumi-pos/api-client";
import { api } from "@/lib/api";

export type Outlet = components["schemas"]["OutletSettings"];

// Pages share the selected outlet through ?outlet= so links and reloads keep it.
export function useOutletSelection() {
  const router = useRouter();
  const pathname = usePathname();
  const selected = useSearchParams().get("outlet");
  const [outlets, setOutlets] = useState<Outlet[] | null>(null);

  useEffect(() => {
    api.GET("/v1/backoffice/outlets").then(({ data }) => setOutlets(data?.items ?? []));
  }, []);

  const outlet = outlets?.find((o) => o.id === selected) ?? outlets?.[0] ?? null;
  const select = (id: string) => router.replace(`${pathname}?outlet=${id}`);
  return { outlets, outlet, select, setOutlets };
}

export function OutletPicker({ outlets, outlet, select }: { outlets: Outlet[]; outlet: Outlet; select: (id: string) => void }) {
  if (outlets.length < 2) return null;
  return (
    <label className="field narrow">
      <span>Outlet</span>
      <select value={outlet.id} onChange={(e) => select(e.target.value)}>
        {outlets.map((o) => (
          <option key={o.id} value={o.id}>
            {o.name}
          </option>
        ))}
      </select>
    </label>
  );
}
