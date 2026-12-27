const BACKEND_URL = process.env.BACKEND_INTERNAL_URL ?? "http://localhost:8080";

/** @type {import('next').NextConfig} */
const nextConfig = {
  // Emits .next/standalone (a minimal server.js plus only the node_modules
  // it traces as needed), so the Docker runtime image skips `npm ci`.
  output: "standalone",
  poweredByHeader: false,
  images: {
    remotePatterns: [{ protocol: "https", hostname: "images.unsplash.com" }],
  },
  // Sent with every page: no other site can show ours in a frame (to trick
  // someone into clicking it), and browsers stick to https for 30 days after
  // an https visit. They ignore that last one over plain http.
  async headers() {
    return [{
      source: "/:path*",
      headers: [
        { key: "Content-Security-Policy", value: "frame-ancestors 'self'" },
        { key: "X-Frame-Options", value: "SAMEORIGIN" },
        { key: "X-Content-Type-Options", value: "nosniff" },
        { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
        { key: "Strict-Transport-Security", value: "max-age=2592000" },
      ],
    }];
  },
  // Local dev only in practice: under docker-compose, nginx sends /api/*
  // straight to the backend before it reaches Next. Note this is resolved
  // at `next build` time, so the Dockerfile passes BACKEND_INTERNAL_URL as
  // a build arg.
  //
  // Proxies the whole /api/* surface to the backend at the routing layer, so
  // client components can just call relative /api/... paths same-origin (no
  // CORS) without a hand-written route handler per backend endpoint — this
  // covers every future mutation (auth, ordering, etc.), not just today's one.
  async rewrites() {
    return [
      { source: "/api/:path*", destination: `${BACKEND_URL}/api/:path*` },
      { source: "/uploads/:path*", destination: `${BACKEND_URL}/uploads/:path*` },
    ];
  },
};

export default nextConfig;
