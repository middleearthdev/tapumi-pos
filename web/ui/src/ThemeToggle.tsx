"use client";

import { useSyncExternalStore } from "react";
import { Icon } from "./Icon";
import { currentColorMode, setColorMode, subscribeColorMode, type ColorMode } from "./colorMode";

// Light/dark switch; light until the owner picks dark.
export function ThemeToggle() {
  const mode = useSyncExternalStore<ColorMode | undefined>(subscribeColorMode, currentColorMode, () => undefined);
  const next: ColorMode = mode === "dark" ? "light" : "dark";
  return (
    <button
      type="button"
      className="icon-btn"
      aria-label={next === "dark" ? "Mode gelap" : "Mode terang"}
      title={next === "dark" ? "Mode gelap" : "Mode terang"}
      onClick={() => setColorMode(next)}
    >
      <Icon name={mode === "dark" ? "sun" : "moon"} size={18} />
    </button>
  );
}
