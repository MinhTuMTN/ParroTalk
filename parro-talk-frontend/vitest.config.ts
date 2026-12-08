import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";
import path from "node:path";

export default defineConfig({
  plugins: [react()],
  test: {
    environment: "jsdom",
    globals: true,
    setupFiles: ["./vitest.setup.ts"],
    include: [
      "lib/__tests__/**/*.test.ts",
      "features/practice/**/__tests__/**/*.test.tsx",
      "features/practice/**/__tests__/**/*.test.ts",
      "features/vocabulary/components/custom-lists/**/__tests__/**/*.test.tsx",
    ],
  },
  resolve: {
    alias: {
      "@": path.resolve(__dirname, "."),
    },
  },
});
