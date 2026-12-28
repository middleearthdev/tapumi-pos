"use client";

import { useCallback, useEffect, useState } from "react";

// Loads once on mount; failed separates "no data yet" from "the server did not answer".
export function useLoad<T>(load: () => Promise<{ data?: T }>) {
  const [data, setData] = useState<T | null>(null);
  const [failed, setFailed] = useState(false);
  const run = useCallback(() => {
    load()
      .then((r) => (r.data ? setData(r.data) : setFailed(true)))
      .catch(() => setFailed(true));
    // eslint-disable-next-line react-hooks/exhaustive-deps -- callers pass an inline request that never changes
  }, []);
  useEffect(run, [run]);
  return { data, setData, failed };
}
