import { imageFiles, readImage } from "@/lib/guide";

export const dynamic = "force-static";
export const dynamicParams = false;
export const generateStaticParams = () => imageFiles().map((file) => ({ file }));

export async function GET(_: Request, { params }: { params: Promise<{ file: string }> }) {
  const { file } = await params;
  if (!imageFiles().includes(file)) return new Response(null, { status: 404 });
  return new Response(new Uint8Array(readImage(file)), { headers: { "Content-Type": "image/webp" } });
}
