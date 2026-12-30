import { fileURLToPath, URL } from "node:url";

import uniModule from "@dcloudio/vite-plugin-uni";
import { defineConfig, type PluginOption } from "vite";
import UnoCSS from "unocss/vite";

// @dcloudio/vite-plugin-uni 是 CJS 产物，ESM 配置加载时 default 互操作取函数本体
const uni = ((uniModule as { default?: unknown }).default ?? uniModule) as () => PluginOption;

export default defineConfig({
  plugins: [uni(), UnoCSS()],
  resolve: {
    alias: {
      "@": fileURLToPath(new URL("./src", import.meta.url)),
    },
  },
  // H5 调试走同源代理：浏览器直连 5173 -> 代理到后端，避免跨域（服务端按定稿不开 CORS）。
  // 与 web 端同一口径（web/vite.config.ts 的 server.proxy）；App 端无 dev server，不受此影响。
  server: {
    proxy: {
      "/api": {
        target: process.env.VITE_PROXY_TARGET ?? "http://localhost:8083",
        changeOrigin: true,
      },
    },
  },
});
