import { fileURLToPath, URL } from 'node:url'
import tailwindcss from '@tailwindcss/vite'
import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'

// 供应商门户 (批次③): 独立 dev server 端口 5175 (主站 5174); 与主站共用 src/ 的设计令牌/字体/mock 数据
// proxy 与主站同一未来后端 8083; mock 先行, 仅占位
export default defineConfig({
  root: fileURLToPath(new URL('./portal', import.meta.url)),
  // portal/ 无 package.json, vite 默认 cacheDir 会向上解析到主站的 node_modules/.vite ——
  // 两个 dev server (5174/5175) configHash 不同, 共用预构建缓存互相判过期 → 浏览器 504 Outdated Optimize Dep 白屏
  cacheDir: fileURLToPath(new URL('./node_modules/.vite-portal', import.meta.url)),
  plugins: [vue(), tailwindcss()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  publicDir: fileURLToPath(new URL('./public', import.meta.url)),
  // guide.html = 供应商使用手册(免登录静态页, 随门户构建产物发布, 不进 SPA 路由)
  build: {
    rollupOptions: {
      input: {
        index: fileURLToPath(new URL('./portal/index.html', import.meta.url)),
        guide: fileURLToPath(new URL('./portal/guide.html', import.meta.url)),
      },
    },
  },
  server: {
    host: '0.0.0.0',
    port: 5175,
    proxy: {
      '/api': {
        target: process.env.VITE_PROXY_TARGET ?? 'http://localhost:8083',
        changeOrigin: true,
      },
    },
  },
})
