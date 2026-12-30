# 样式与组件硬口径（AI 速查）

> 设计令牌真值 = `web/src/assets/main.css`（`@theme`）；交互样张 = 前端路由 `/lab`；自动审计规则 = `web/tools/style-audit/rules/`。本页不抄写全量 token 表或组件 props，只留硬口径与组件选型。

## 1. 硬口径

- **零自造色值/圆角/阴影**：一律用 `@theme` 令牌；浮层（Toast/Tooltip/Popover）只用实底 `--color-toast-*` + `text-on-accent`，禁 `*-soft`（内嵌 badge/chip 专用）。
- **单行筛选条 36px 等高**：搜索框 `h-9`、`OaSelect` 显式 `size="md"`、`MultiSelect` 不传 size；`sm`（32px）只留分页器与面板内紧凑选择。
- **下拉无「全部」选项**：空值 `''` 即全集，语义写进 placeholder，清空走自带 ❌ 钮；`OaSelect` 常驻打字搜索（禁 `:searchable`）。
- **主站业务列表采用单层表格**。页面使用浅灰底色，列表用一层浅色表格面承载，去除外卡与内表叠套的线框。表格行用浅横线分隔，列头用统一浅灰底色和更清晰的字重区分，保留排序、筛选和冲突的识别。吸顶列头及冻结列头使用对应的实底色。
- **页面零操作指引文案**：空态/警示只陈述事实，不写「请先…/点击右上角…/请联系…」。
- **高密居中弹窗契约**：业务新建/编辑/详情浮层一律使用 `Drawer` 高密居中弹窗壳（`40px` 顶栏 / `44px` 底栏 / `rounded-[10px]` / 叠层栈控 `Esc`）+ `useFormDirty` + `:dirty` + `:busy` + `useResetOnOpen`，操作钮放 `#footer`，不在内容区自包整层滚动。新表单默认采用**凭证栅格**排版（`OaVoucherGrid` / `OaVoucherCell` / `OaVoucherSection`）。

## 2. 形态 → 钦定组件速查

| 场景 | 钦定件（用法照 `/lab` 或同域消费方） |
|---|---|
| 主站业务列表（筛选、表格、分页） | 左侧筛选栏 + `ListPane` + `TablePager`，页面及栏目操作由顶栏承载 |
| 单选 / 多选 / 日期 | `OaSelect`（`size="md"`）/ `MultiSelect` / `OaDateField` |
| 高密居中弹窗（新增/编辑/详情） | `Drawer`（`size="sm\|md\|lg\|xl"`，不写 px） |
| 新建/编辑表单布局 | **凭证栅格**（`OaVoucherGrid` / `OaVoucherCell` / `OaVoucherSection`） |
| 危险二次确认 | `ConfirmBox` |
| 状态徽标 / 提示条 | `StatusBadge` / `Banner` |
| 写反馈浮层 | `submitWithToast`（唯一出口） |
