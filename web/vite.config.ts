import { fileURLToPath, URL } from 'node:url'
import tailwindcss from '@tailwindcss/vite'
import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'
import { configDefaults } from 'vitest/config'
import { stripMockSeedPlugin } from './tools/vite-strip-mock-seed'

// dev 5174 (避让 oa-rewrite web 的 5173); proxy 指向本项目未来后端 8083 (避让 oa-rewrite 8082 / oa-dev 8081)
// mock 先行: 未接后端前页面数据走 src/api/mock, proxy 仅占位
export default defineConfig({
  plugins: [stripMockSeedPlugin(), vue(), tailwindcss()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  build: {
    rollupOptions: {
      output: {
        manualChunks(id) {
          if (!id.includes('node_modules')) return
          if (/[\\/]node_modules[\\/](?:vue|@vue|vue-router|pinia)[\\/]/.test(id)) return 'vue-vendor'
          if (/[\\/]node_modules[\\/]lucide-vue-next[\\/]/.test(id)) return 'icons-vendor'
          if (/[\\/]node_modules[\\/]qrcode[\\/]/.test(id)) return 'qrcode-vendor'
        },
      },
    },
  },
  server: {
    port: 5174,
    proxy: {
      '/api': {
        target: process.env.VITE_PROXY_TARGET ?? 'http://localhost:8083',
        changeOrigin: true,
      },
    },
    // watch 只盯源码: 后台改 harness 文档/跑门禁曾把走查页整页 page reload (2026-10-16 12:36-12:39
    // .run/web.log 一串 page reload .agents/AGENTS.md), 客户列表时有时无即此因; src/portal/public 照常热更
    watch: {
      ignored: ['**/tests/**', '**/.agents/**', '**/docs/**', '**/tools/**', 'AGENTS.md', '*.sh', '*.mjs'],
    },
  },
  test: {
    environment: 'node',
    // threads 池比 forks 快 ~20%（2026-12-16 实测 28.2s→22.6s，309 文件同绿）
    pool: 'threads',
    exclude: [...configDefaults.exclude, 'tests/e2e/**', 'refer/**'],
    // 15s 全局单测超时 (默认 5s): 重型 mount/守卫用例在 fast 并行泳道 CPU 争抢下易超 5s 假红 (2026-12-17 固资数据权限刀实测 render/menu-permission-filter 隔离绿、满载红), 内容断言不变只给足余量
    testTimeout: 15000,
  },
})
