export type ColorMode = "light" | "dark";

const key = "tapumi-pos-color-mode";

// Runs in <head> before paint so a saved choice never flashes the other theme.
export const colorModeScript = `try{var m=localStorage.getItem("${key}");if(m==="light"||m==="dark")document.documentElement.dataset.theme=m}catch(e){}`;

// Light unless the owner picked dark; the device setting is ignored.
export function currentColorMode(): ColorMode {
  return document.documentElement.dataset.theme === "dark" ? "dark" : "light";
}

const listeners = new Set<() => void>();

// For useSyncExternalStore: re-read on a switch click.
export function subscribeColorMode(onChange: () => void): () => void {
  listeners.add(onChange);
  return () => {
    listeners.delete(onChange);
  };
}

export function setColorMode(mode: ColorMode) {
  document.documentElement.dataset.theme = mode;
  for (const l of listeners) l();
  try {
    localStorage.setItem(key, mode);
  } catch {
    // private mode or blocked storage: the choice lasts for this page only
  }
}
