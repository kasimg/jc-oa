import { fileURLToPath, URL } from "node:url";

import { defineConfig } from "vitest/config";

// 单测跑纯逻辑与守卫扫描，不加载 uni 插件（避免 vitest 拖起整套 App 编译链）
export default defineConfig({
  resolve: {
    alias: {
      "@": fileURLToPath(new URL("./src", import.meta.url)),
    },
  },
  test: {
    environment: "node",
    include: ["tests/**/*.test.ts"],
  },
});
