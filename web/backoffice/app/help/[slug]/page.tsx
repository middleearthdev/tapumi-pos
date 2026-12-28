import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { guides, renderGuide } from "@/lib/guide";

type Props = { params: Promise<{ slug: string }> };

export const dynamicParams = false;
export const generateStaticParams = () => guides.map(({ slug }) => ({ slug }));

const find = async (params: Props["params"]) => {
  const { slug } = await params;
  return guides.find((g) => g.slug === slug) ?? notFound();
};

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const guide = await find(params);
  return { title: guide.title, description: guide.summary };
}

export default async function GuidePage({ params }: Props) {
  const guide = await find(params);
  const { html, headings } = renderGuide(guide);
  return (
    <div className="help-page">
      <aside className="help-side">
        <nav aria-label="Panduan">
          {guides.map((g) => (
            <Link key={g.slug} href={`/help/${g.slug}/`} className="nav-link" aria-current={g.slug === guide.slug ? "page" : undefined}>
              {g.title}
            </Link>
          ))}
        </nav>
        <nav aria-label="Isi panduan" className="help-toc">
          <div className="nav-group">Isi panduan</div>
          {headings.map((h) => (
            <a key={h.id} href={`#${h.id}`}>
              {h.text}
            </a>
          ))}
        </nav>
      </aside>
      <main className="card help-article">
        <h1>{guide.title}</h1>
        {/* our own markdown from docs/guide, rendered at build time */}
        <div dangerouslySetInnerHTML={{ __html: html }} />
      </main>
    </div>
  );
}
