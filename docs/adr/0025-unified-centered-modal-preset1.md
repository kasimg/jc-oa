# 统一居中弹窗规范：预设 1 · 清透白卡

原站 `Drawer.vue` 与 `SettleWideModal.vue` 并存两套顶底栏壳；业务表单曾采用「凭证栅格」（`OaVoucherGrid` / `OaVoucherCell` / `OaVoucherSection`）与旧双列 `OaFieldGroup` 并行形态。随着结算家族与高频长表单持续演进，无框嵌入态与独立描边筛选栏出现心智分裂，长表单缺乏语义分组、折叠保值与首错定位机制。

我们决定将主站全部业务居中弹窗与供应商门户 3 处自绘居中弹窗统一收编至**预设 1 · 清透白卡**（承接并取代 `docs/adr/0024-centered-modal-forms-and-sidebar-hierarchy.md` 中关于表单视觉分组形态的条款，同时彻底清理原凭证栅格；保留居中弹窗表单适用范围、高密居中弹窗壳、四档宽度、`role="dialog" aria-modal="true"` 与叠层栈控 `Esc` 契约）。

## 核心契约

1. **统一弹窗壳（`Drawer.vue` + `SettleWideModal.vue` 薄封装）**：
   - `40px` 浅灰顶栏（`bg-page/70`、`border-b border-line`）+ 7px 模块语义色圆点 + `28×28` 无框关闭钮（`aria-label="关闭"`，`busy` 时禁用）。
   - 纯白主体区（`bg-bg`），独立滚动，内距 `px-[14px] py-[12px]`；打印态自动解除裁切。
   - `min-h-[44px]` 浅灰双行底栏（`bg-page/70`、`border-t border-line`），支持 `#footer` 与第二行 `#footer-hint`（操作钮与校验/状态提示分流，不在 `sm`/`md` 弹窗底栏内联文本输入框）。
   - 四档宽度维持 `sm(560px)` / `md(880px)` / `lg(1120px)` / `xl(min(1600px, 96vw))`。
   - `SettleWideModal.vue` 收缩为 `Drawer` `size="xl"` 的薄封装，不再维护第二套顶底栏。
   - `ConfirmBox.vue` 维持 `role="alertdialog"`；`MenuSearch.vue` 维持独立专职命令面板壳。

2. **共享分组卡片与表单字段原语（`OaModalCard.vue` / `OaFormField.vue` / `useModalForm.ts`）**：
   - **`OaModalCard`**：
     - `tone="section"`（默认）：`rounded-[10px]` 细灰框白卡，**严禁设置 `overflow-hidden`**，以防内部 `OaSelect` / `MultiSelect` / `OaDateField` 浮层被裁切。
       - 传 `title` 或 `#header`：有头可折叠分组卡，默认展开、`v-show` 收起保值；带 7px 彩色圆点与 `3.5px` 左竖条；静止态浅灰卡头 + 淡左竖条，`focusin` 切换实竖条 + 淡底 + 组色标题箭头；收起且 `errorCount > 0` 时竖条切红并显示 `<NotifyBadge />` 红点 + `N 项错误`。
       - 无 `title` 且无 `#header`：短表单无头细灰框白卡，不渲染冗余卡头。
     - `tone="table"`：`rounded-[12px]` 主明细表白卡（承接 `.sd-grid` 竖线表格）。
     - `tone="accent"`：`rounded-[10px]` 青蓝淡边渐变卡（对照/累计/提示区）。
   - **`OaFormField`**：上方 `12px` 加粗标签（必填 `*` 紧随标签）+ 独立描边控件槽位 + 就近红字 `.oa-field-error`（标记 `data-error="true"` 供首错定位）。
   - **6 大模块色与环状有序色盘（`useModalForm.ts`）**：复用 `railLayout.ts` 模块语义色，固定顺序 `['business', 'admin', 'personal', 'finance', 'hr', 'system']`；弹窗按所属路由自动映射起步色（支持显式 `module` 覆盖），子分组按渲染序号自动轮取。
   - **首错展开定位**：`useModalValidation().focusFirstError()` 在提交校验失败时自动展开首个含错已收起分组、滚动并聚焦首错控件，并提取首条错误摘要供底栏 `#footer-hint` 展示。

3. **供应商门户 3 处自绘居中弹窗对齐**：
   - `web/portal/src/views/settle/BillGenModal.vue` 与 `web/portal/src/views/settle/index.vue`（驳回、上传材料）对齐 `rounded-[10px]`、松墨柔环阴影、`40px` 浅灰顶栏、`min-h-[44px]`/`h-[44px]` 浅灰底栏、无框关闭钮与细灰框白卡契约。

4. **旧组件与样式彻底退场**：
   - 删除 `OaVoucherGrid.vue`、`OaVoucherCell.vue`、`OaVoucherSection.vue`、`OaFieldGroup.vue` 及 `web/src/assets/main.css` 中 `.oa-vgrid` 样式块；全仓（含主站与门户）零残留，由 `web/tests/popup-close-contract.test.ts` 与 `web/tests/style-unify-d5.test.ts` 锁死零回潮。

## 影响与后果

- `docs/adr/0024-centered-modal-forms-and-sidebar-hierarchy.md` 中关于无卡片外框分组的视觉条款标记为已由本 ADR 取代，原存量凭证栅格已完成清零。
- 同步更新 `docs/样式tokens.md`、`web/.agents/rules/红线总纲.md` 与 `GLOSSARY.md` 中相关口径。
