import type { Metadata } from "next";
import Link from "next/link";
import { BrandLogo } from "@tapumi-pos/ui";
import { ThemeToggle } from "@tapumi-pos/ui/ThemeToggle";
import "./help.css";

export const metadata: Metadata = {
  title: { default: "Help Center", template: "%s · Help Center" },
  description: "Cara memakai aplikasi kasir dan backoffice untuk owner, manajer, dan kasir.",
};

// Public on purpose: cashiers and managers have no backoffice account.
export default function HelpLayout({ children }: { children: React.ReactNode }) {
  return (
    <div className="help">
      <header className="help-top">
        <Link href="/help/" aria-label="Help Center">
          <BrandLogo />
        </Link>
        <span className="grow" />
        <ThemeToggle />
        <Link href="/" className="btn">
          Open backoffice
        </Link>
      </header>
      {children}
    </div>
  );
}
