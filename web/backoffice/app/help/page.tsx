import Link from "next/link";
import { Icon } from "@tapumi-pos/ui/Icon";
import { guides } from "@/lib/guide";

export default function HelpPage() {
  return (
    <main className="help-home">
      <h1>Help Center</h1>
      <p className="muted">Pilih panduan sesuai peran kamu.</p>
      <div className="help-cards">
        {guides.map((g) => (
          <Link key={g.slug} href={`/help/${g.slug}/`} className="card help-card">
            <Icon name={g.icon} />
            <h2>{g.title}</h2>
            <p className="muted">{g.summary}</p>
          </Link>
        ))}
      </div>
      <section className="card help-print">
        <div className="grow">
          <h2>Lembar kasir</h2>
          <p className="muted">Ringkasan satu halaman A4 untuk dicetak dan ditempel di dekat tablet kasir.</p>
        </div>
        <a className="btn btn-primary" href="/help/lembar-kasir.html" target="_blank" rel="noopener">
          <Icon name="file" size={18} /> Open cashier sheet
        </a>
      </section>
    </main>
  );
}
