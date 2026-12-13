"use client";

import { useEffect, useState } from "react";
import { api } from "@/lib/api";

type Status = "checking" | "ok" | "down";

const label: Record<Status, string> = {
  checking: "Memeriksa koneksi ke server…",
  ok: "Server terhubung.",
  down: "Server tidak bisa dihubungi. Coba lagi sebentar lagi.",
};

export function ApiStatus() {
  const [status, setStatus] = useState<Status>("checking");
  const [version, setVersion] = useState("");

  useEffect(() => {
    let active = true;
    api
      .GET("/v1/health")
      .then(({ data }) => {
        if (!active) return;
        setStatus(data?.status === "ok" ? "ok" : "down");
        setVersion(data?.version ?? "");
      })
      .catch(() => active && setStatus("down"));
    return () => {
      active = false;
    };
  }, []);

  return (
    <p role="status" style={{ fontSize: 14 }}>
      {label[status]}
      {version && ` (${version})`}
    </p>
  );
}
