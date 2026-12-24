import type { NextConfig } from "next";

// Static export served by Caddy, which also proxies /v1 to the API on the same origin (docs/ARCHITECTURE.md).
// next dev has no Caddy, so it rewrites /v1 to the local API instead; rewrites cannot exist in an export build.
const isDev = process.env.NODE_ENV === "development";
const apiBaseUrl = process.env.API_BASE_URL ?? "http://localhost:8080/v1";

const nextConfig: NextConfig = {
  output: isDev ? undefined : "export",
  // bottom right: the default corner covers the theme switch in the sidebar
  devIndicators: { position: "bottom-right" },
  trailingSlash: true,
  // /v1 API paths have no trailing slash; without this next dev redirects /v1/health to /v1/health/
  skipTrailingSlashRedirect: true,
  images: { unoptimized: true },
  transpilePackages: ["@tapumi-pos/api-client", "@tapumi-pos/ui"],
  ...(isDev && {
    rewrites: async () => [{ source: "/v1/:path*", destination: `${apiBaseUrl}/:path*` }],
  }),
};

export default nextConfig;
