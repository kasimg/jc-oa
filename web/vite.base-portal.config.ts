import { fileURLToPath, URL } from 'node:url'
import tailwindcss from '@tailwindcss/vite'
import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'

// 基地门户: 独立 dev server 端口 5176 (主站 5174, 供应商门户 5175);
// 复用主站 src/assets/main.css 设计令牌、字体与 Cookie Session 认证通道。
export default defineConfig({
  root: fileURLToPath(new URL('./base-portal', import.meta.url)),
  // 独立预构建缓存目录，避免与主站 (5174) / 供应商门户 (5175) 互判缓存过期
  cacheDir: fileURLToPath(new URL('./node_modules/.vite-base-portal', import.meta.url)),
  plugins: [vue(), tailwindcss()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  publicDir: fileURLToPath(new URL('./public', import.meta.url)),
  build: {
    rollupOptions: {
      input: {
        index: fileURLToPath(new URL('./base-portal/index.html', import.meta.url)),
      },
    },
  },
  server: {
    host: '0.0.0.0',
    port: 5176,
    proxy: {
      '/api': {
        target: process.env.VITE_PROXY_TARGET ?? 'http://localhost:8083',
        changeOrigin: true,
      },
    },
  },
})
