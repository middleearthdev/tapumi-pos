"use client";

import { createContext, useContext, useEffect, useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { api } from "@/lib/api";
import { useSession } from "@/lib/session";

export type Outlet = components["schemas"]["OutletSettings"];

interface Selection {
  outlets: Outlet[];
  outlet: Outlet | null;
  select: (id: string) => void;
  replace: (outlet: Outlet) => void;
}

const OutletContext = createContext<Selection | null>(null);

const storageKey = (merchantId: string) => `tapumi-pos.outlet.${merchantId}`;

function readStored(merchantId: string): string | null {
  try {
    return window.localStorage.getItem(storageKey(merchantId));
  } catch {
    return null;
  }
}

// One outlet choice for every page, kept per merchant in this browser.
export function OutletProvider({ children }: { children: React.ReactNode }) {
  const merchantId = useSession().merchant.id;
  const [outlets, setOutlets] = useState<Outlet[] | null>(null);
  const [selected, setSelected] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    api
      .GET("/v1/backoffice/outlets")
      .then(({ data }) => data?.items ?? [])
      .catch(() => [])
      .then((items) => {
        if (!active) return;
        setSelected(readStored(merchantId));
        setOutlets(items);
      });
    return () => {
      active = false;
    };
  }, [merchantId]);

  if (outlets === null) return <p className="state">Memuat outlet…</p>;

  const value: Selection = {
    outlets,
    outlet: outlets.find((o) => o.id === selected) ?? outlets[0] ?? null,
    select: (id) => {
      setSelected(id);
      try {
        window.localStorage.setItem(storageKey(merchantId), id);
      } catch {
        // blocked storage: the choice lasts until reload
      }
    },
    replace: (o) => setOutlets((list) => list?.map((x) => (x.id === o.id ? o : x)) ?? null),
  };
  return <OutletContext.Provider value={value}>{children}</OutletContext.Provider>;
}

export function useOutletSelection(): Selection {
  const s = useContext(OutletContext);
  if (!s) throw new Error("useOutletSelection outside OutletProvider");
  return s;
}
