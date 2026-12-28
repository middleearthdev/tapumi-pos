import type { components } from "@tapumi-pos/api-client";
import { Icon } from "@tapumi-pos/ui/Icon";

type Onboarding = components["schemas"]["AdminOnboarding"];

const steps: [keyof Onboarding, string][] = [
  ["ownerSignedIn", "Owner masuk"],
  ["menuFilled", "Menu terisi"],
  ["devicePaired", "Tablet terpasang"],
  ["pinReady", "PIN siap"],
  ["firstSale", "Penjualan pertama"],
];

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
