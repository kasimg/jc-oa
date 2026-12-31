# 样式与组件硬口径（AI 速查）

> 设计令牌真值 = `web/src/assets/main.css`（`@theme`）；交互样张 = 前端路由 `/lab`；自动审计规则 = `web/tools/style-audit/rules/`。本页不抄写全量 token 表或组件 props，只留硬口径与组件选型。

## 1. 硬口径

- **零自造色值/圆角/阴影**：一律用 `@theme` 令牌；浮层（Toast/Tooltip/Popover）只用实底 `--color-toast-*` + `text-on-accent`，禁 `*-soft`（内嵌 badge/chip 专用）。
- **单行筛选条 36px 等高**：搜索框 `h-9`、`OaSelect` 显式 `size="md"`、`MultiSelect` 不传 size；`sm`（32px）只留分页器与面板内紧凑选择。
- **下拉无「全部」选项**：空值 `''` 即全集，语义写进 placeholder，清空走自带 ❌ 钮；`OaSelect` 常驻打字搜索（禁 `:searchable`）。
- **主站业务列表采用单层表格**。页面使用浅灰底色，列表用一层浅色表格面承载，去除外卡与内表叠套的线框。表格行用浅横线分隔，列头用统一浅灰底色和更清晰的字重区分，保留排序、筛选和冲突的识别。吸顶列头及冻结列头使用对应的实底色。
- **页面零操作指引文案**：空态/警示只陈述事实，不写「请先…/点击右上角…/请联系…」。
- **6 档语义层级令牌（ADR 0029）**：禁裸 `z-50` / `z-[60]` / `z-[100]`，统一使用 `web/src/assets/main.css` `@theme` 中的 6 档语义令牌（`z-[var(--z-*)]`），由 `ctrl.z-index` 审计规则守护：`--z-sticky: 20`（吸顶表头/冻结列/面板吸顶头）、`--z-chrome: 30`（顶栏/侧栏/筛选栏）、`--z-popover: 40`（普通内联下拉/悬浮提示）、`--z-modal: 50`（居中弹窗/抽屉）、`--z-modal-popover: 60`（`Teleport to="body"` 浮层/二级叠层弹窗/操作菜单）、`--z-toast: 70`（确认框/全局 Toast/命令面板）。
- **表格列宽持久化与模块色主题（ADR 0028 / ADR 0029）**：`OaTable` 拖拽列宽后按「当前路由路径 + `tableKey`（缺省回退列 key 签名）」持久化至 `localStorage`（仅存拖过的列，`try/catch` 兼容无痕/禁存储）；双击表头拖拽线还原单列默认宽度；仅当存在自定义列宽时，在 `TablePager` 页脚右侧显示「重置列宽」按钮一键清空。主站 6 大一级模块按路由自动注入模块色轻染（门户与匿名入职页保持独立）。
- **高密居中弹窗契约（ADR 0025 · 预设 1 · 清透白卡）**：业务新建/编辑/详情浮层一律使用 `Drawer` 高密居中弹窗壳（`40px` 浅灰顶栏 + 模块色圆点 + `28×28` 无框关闭钮 / `bg-bg` 主体 / `min-h-[44px]` 浅灰双行底栏 / `rounded-[10px]` / 叠层栈控 `Esc`）+ `useFormDirty` + `:dirty` + `:busy` + `useResetOnOpen`，操作钮放 `#footer`，不在内容区自包整层滚动。居中弹窗表单统一采用**预设 1 · 清透白卡**排版（`OaModalCard` / `OaFormField` / `useModalForm`），`section` 卡严禁设 `overflow-hidden`，详见 [ADR 0025](adr/0025-unified-centered-modal-preset1.md)（适用范围见 [ADR 0024](adr/0024-centered-modal-forms-and-sidebar-hierarchy.md)）。

## 2. 形态 → 钦定组件速查

| 场景 | 钦定件（用法照 `/lab` 或同域消费方） |
|---|---|
| 主站业务列表（筛选、表格、分页） | 左侧筛选栏 + `ListPane` + `TablePager`，页面及栏目操作由顶栏承载 |
| 单选 / 多选 / 日期 | `OaSelect`（`size="md"`）/ `MultiSelect` / `OaDateField` |
| 高密居中弹窗（新增/编辑/详情） | `Drawer`（`size="sm\|md\|lg\|xl"`，不写 px） |
| 居中弹窗表单 | **预设 1 · 清透白卡**（`OaModalCard` / `OaFormField` / `useModalForm`：上方标签、独立描边控件，短表单无头白卡，长表单可逐组收起；多行计价与结算明细保留表格） |
| 危险二次确认 | `ConfirmBox` |
| 状态徽标 / 提示条 | `StatusBadge` / `Banner` |
| 写反馈浮层 | `submitWithToast`（唯一出口） |
