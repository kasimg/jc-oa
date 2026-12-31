# 0030 · 生产构建期条件剥离 `seed/mock` 数据模块

## 决定

在 `web/vite.config.ts` 中通过构建期条件虚拟 stub 插件（`web/tools/vite-strip-mock-seed.ts`）剥离 `src/data/` 下 16 个纯 `*.seed.*` 与 `settleCustomerMock.ts` 模块：

- 仅当 `command === 'build'` 且 `VITE_API_DOMAINS !== 'mock'` 时生效，将上述模块替换为仅导出空数组与 fail-fast 抛错函数桩（`Error('mock disabled in production build')`）的虚拟 stub（`.json` 返回 `[]`），生产产物零打包纯种子与 mock 数据。
- 保留 `dev`、Vitest 单测及 `VITE_API_DOMAINS=mock` 构建的完整同步种子与降轨能力，不改动现有数据模块顶层同步 `reactive(seedRows(...))` 导出契约。
- `system.seed.ts` 持有真轨运行期依赖的静态字典/流程/消息模板基线（`DICT_ROWS` / `SYS_FLOWS` / `MSG_TPLS`），刻意排除不剥离；`acct.ts` 中唯一真轨消费的 `E5-1` 警示文案内联到 `acct.ts` 以解耦 `acct.seed.ts`。

## 理由

`src/data/` 在真 API 模式下通过 `seedRows` 本就返回空数组 `[]`，静态 `import` 种子仅导致 Rollup 无法 tree-shake 而白白打进生产包（实测剥离后生产 JS 净减 112.7 KB）。构建期条件 stub 改动最小、零业务风险，且无需大面积改写依赖同步初始值的 Vitest 单测。

## 否掉了什么

- **改写数据模块为异步 `await import()` 懒加载**：需破坏顶层同步 `reactive` 初始化契约并同步改造大批 Vitest 单测，投入产出比低。
- **直接删除 `.seed.ts` 与 mock 分支**：丧失 `VITE_API_DOMAINS=mock` 离线回归与降轨能力。
- **维持现状不做剥离**：生产包持续携带百 KB 级无用种子数据。
