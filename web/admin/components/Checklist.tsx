import type { components } from "@tapumi-pos/api-client";
import { Icon } from "@tapumi-pos/ui/Icon";

export type Onboarding = components["schemas"]["AdminOnboarding"];

export type StepKey = "ownerSignedIn" | "menuFilled" | "devicePaired" | "pinReady" | "firstSale";

const steps: [StepKey, string][] = [
  ["ownerSignedIn", "Owner masuk"],
  ["menuFilled", "Menu terisi"],
  ["devicePaired", "Tablet terpasang"],
  ["pinReady", "PIN siap"],
  ["firstSale", "Penjualan pertama"],
];

export function nextStep(state: Onboarding): StepKey | undefined {
  return steps.find(([key]) => !state[key])?.[0];
}

// The five steps as a track, for the merchant page where one outlet has the full width.
export function OnboardingTrack({ state }: { state: Onboarding }) {
  const next = nextStep(state);
  const done = steps.filter(([key]) => state[key]).length;
  return (
    <div className="track-wrap">
      <div className="small muted">
        {done} dari {steps.length} langkah selesai
      </div>
      <ol className="track">
        {steps.map(([key, label]) => (
          <li key={key} data-state={state[key] ? "done" : key === next ? "next" : undefined}>
            <span className="track-dot">{state[key] && <Icon name="tick" size={14} />}</span>
            <span>{label}</span>
            <span className="sr">{state[key] ? "selesai" : key === next ? "langkah berikutnya" : "belum"}</span>
          </li>
        ))}
      </ol>
    </div>
  );
}

export function Checklist({ state }: { state: Onboarding }) {
  return (
    <ul className="checklist">
      {steps.map(([key, label]) => (
        <li key={key} data-done={state[key] || undefined}>
          <Icon name={state[key] ? "check-circle" : "clock"} size={16} />
          {label}
          <span className="sr">{state[key] ? "selesai" : "belum"}</span>
        </li>
      ))}
    </ul>
  );
}

export function OnboardingPill({ state }: { state: Onboarding }) {
  if (state.complete) return <span className="pill badge-green">Lengkap</span>;
  return <span className={`pill ${state.stuck ? "badge-red" : "badge-orange"}`}>{state.stuck ? "Macet" : "Berjalan"}</span>;
}
