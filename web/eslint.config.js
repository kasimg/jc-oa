// eslint flat config; 页面 views/<name>/index.vue 命名与 multi-word 规则冲突, 关闭
import pluginVue from 'eslint-plugin-vue'
import { defineConfigWithVueTs, vueTsConfigs } from '@vue/eslint-config-typescript'

export default defineConfigWithVueTs(
  {
    // .vite = dev server 依赖预构建缓存 (gitignore 已圈; 本机起 dev 的 Windows 贡献者会生成, 集成机不起 dev 从未撞过 — 2026-12-16 公司资料分配刀收工实测补)
    // vite 加载 vite.config.ts 时会落 .timestamp-*.mjs 临时文件并马上删；并发跑 lint 时扫到会 ENOENT
    ignores: ['dist/**', 'portal/dist/**', 'base-portal/dist/**', 'node_modules/**', 'docs/**', 'refer/**', '.vite/**', '**/*.timestamp-*.mjs'],
  },
  pluginVue.configs['flat/recommended'],
  vueTsConfigs.recommended,
  {
    rules: {
      // 禁 @ts-ignore/@ts-expect-error 描述串缺失 (存量 0, 防新增)
      '@typescript-eslint/ban-ts-comment': 'error',
      'prefer-const': 'error',
      'no-var': 'error',
      // smart: 允许 == null 判空惯用形 (匹配 null+undefined, 改 === null 会变行为)
      'eqeqeq': ['error', 'smart'],
      'object-shorthand': 'error',
      'vue/multi-word-component-names': 'off',
      'vue/no-async-in-computed-properties': 'error',
    },
  },
  {
    // tests/*.ts: 多组件挂载测试 (createApp 直挂多个被测组件, 如 approval-asset-issue-lines) 同文件常态
    files: ['tests/**/*.ts'],
    rules: {
      'vue/one-component-per-file': 'off',
    },
  },
)
