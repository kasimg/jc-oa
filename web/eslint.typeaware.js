// type-aware 高档两条的独立配置 (拷问 Q8-B): projectService 整项目装载 ~90s, 不进 fast —— full 档跑:
//   pnpm exec eslint --config eslint.typeaware.js src portal/src --max-warnings 0
// 与主 eslint.config.js 分文件, 防 projectService 全局作用搅动 tests 的解析 (2026-10-14 实测教训)。
// recommendedTypeChecked 自带规则全关 —— 本配置只管下面两条, 其余纪律面归主配置。
import pluginVue from 'eslint-plugin-vue'
import { defineConfigWithVueTs, vueTsConfigs } from '@vue/eslint-config-typescript'
import tseslint from 'typescript-eslint'

const ONLY = {
  '@typescript-eslint/no-unnecessary-condition': 'error',
  '@typescript-eslint/restrict-template-expressions': 'error',
}

export default defineConfigWithVueTs(
  {
    ignores: ['dist/**', 'portal/dist/**', 'node_modules/**', 'docs/**', 'refer/**', 'tests/**', 'tools/**'],
  },
  pluginVue.configs['flat/recommended'],
  vueTsConfigs.recommendedTypeChecked,
  {
    files: ['src/**/*.ts', 'src/**/*.vue', 'portal/src/**/*.ts', 'portal/src/**/*.vue'],
    languageOptions: {
      parserOptions: { projectService: true, tsconfigRootDir: import.meta.dirname },
    },
    rules: {
      // vue 插件规则同样只留 NONE (multi-word 等 views/<name>/index.vue 约定在主配置已 off, 这里得重复关)
      ...Object.fromEntries(Object.keys(pluginVue.rules ?? {}).map((k) => [`vue/${k}`, 'off'])),
      ...Object.fromEntries(Object.keys(tseslint.plugin.rules ?? {}).map((k) => [`@typescript-eslint/${k}`, 'off'])),
      ...ONLY,
    },
  },
)
