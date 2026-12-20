import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  devIndicators: false,
  // The panel is opened at 127.0.0.1:3000 as well as localhost:3000.
  allowedDevOrigins: ["127.0.0.1"],
  agentRules: false,
  experimental: { agentUpgrade: false },
};

export default nextConfig;
