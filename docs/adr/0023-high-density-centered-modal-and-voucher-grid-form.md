# 高密度居中弹窗与凭证栅格表单规范

原站 `Drawer.vue` 存在右侧抽屉、`dialog`（`ProjDailyModal` 留白大标题风）与 `SettleWideModal`（结算宽弹窗）多套视觉分叉，供应商门户另存 3 处自绘弹窗；现行右侧抽屉左右留白 `px-8`、顶底栏合计约 `135px`、各类表单控件外观雷同，信息密度偏低；且多弹窗叠加时各自监听 `window` 的 `Escape` 存在一次按键连关多层的隐患。

我们决定**彻底退场右侧抽屉形态**，将主站全量弹窗统一为**高密居中弹窗**（取代 `docs/adr/0021-single-hierarchical-sidebar-topbar-and-text-row-actions.md` 第 5 条中沿用的「`Drawer.vue` 三态（`drawer / dialog / modal`）」条款），并同步统一四档宽度、叠层栈控 `Esc`、门户视觉以及**凭证栅格**差异化表单体系：

## 核心契约

1. **右侧抽屉彻底退场与路径兼容**：
   - 主站全部 259 处原右侧抽屉统一改为**高密居中弹窗**，移除右侧滑出布局分支；`FlowNodeDrawer` 保留 `closeOnBackdrop` 点遮罩直接关闭例外，形态同居中。
   - 保留 `Drawer.vue` 文件名、导入路径与既有 `open / title / size / zIndex / dirty / busy / beforeClose / hideHeader` props 兼容，避免 262 处引用与现有门禁/测试大面积震荡；`web/portal/` 3 处自绘居中弹窗同步对齐同一视觉规范。
2. **高密居中弹窗视觉壳与四档宽度**：
   - 外框采用 `rounded-[10px]` 与松墨柔环微阴影（`0 20px 52px rgba(15,35,34,.22), 0 0 0 1px rgba(15,35,34,.08)`），视口帽 `max-h-[92vh]`。
   - 单行顶栏高 `40px`（`px-[14px]`、`border-b border-line`），标题 `14px font-bold` 与副标题/状态徽标同行横排；单行底栏高 `44px`（`bg-page/70` + `border-t border-line`）；主体独立滚动，内边距 `12px 14px`。
   - 宽度扩充为四档：`sm(560px)` / `md(880px)` / `lg(1120px)` / `xl(min(1600px, 96vw))`，将 `SettleWideModal`（4 处）与 `BaseOperatingTaskDetailDrawer`（`oa-wb-panel` 宽度覆写）统一收编进 `xl`，消灭 `variant="modal"` 与自定义宽度覆写。
3. **无障碍角色与叠层栈控 `Esc`**：
   - 全站居中弹窗统一挂 `role="dialog" aria-modal="true"`（`ConfirmBox` 维持 `role="alertdialog"`）。
   - 由模块级打开栈统一管理 `Escape` 监听：按 `Esc` 仅触发最顶层弹窗的关闭判脏流程（上层有 `alertdialog` 时不抢键），彻底消除多层叠窗（`z-50` → `z-[80]`）误关底层问题。
4. **凭证栅格表单、范围划分与差异化控件演进**：
   - 表单采用「浅灰左标签列 + 右控件列」共享 `1px` 细线的 `2` 列（`md`）或 `3` 列（`lg`）**凭证栅格**，单元格统一行高 `33px`，聚焦采用格内 `1.5px` 湖蓝内框，报错采用格内红框 + 右侧紧凑报错胶囊（不增高行高）。
   - **范围划分（栅格内子标题行）**：同构表单字段 `≤ 6` 个不拆；`> 8` 个且跨语义维度时，在单张凭证栅格内用 `26px` 浅色通栏子标题行切分（每段 `3–5` 字段，不拆 `1–2` 字段碎块）；动态子表等异构区块另起独立块。
   - **现有输入组件保留复用、不弃用**：保留 `OaSelect` / `MultiSelect` / `OaDateField` / `OaChoiceField` / `OaTextarea` / `AttachPicker`（继续服务列表筛选栏的 `36px` 独立描边态），通过凭证栅格上下文无框嵌入态自动去框融格；仅做轻量增量扩展（`OaChoiceField` 增 `segmented`、`OaSelect` 增尾部语义图标、新增金额/步进与行内 Switch 原子件及凭证栅格容器）。
   - **两步走落地节奏**：第一批完成全站高密居中壳切换、门户 3 处对齐、凭证栅格与差异化控件基础件及 3 个高频标杆弹窗（`ProjNewModal`、`BankManualModal`、报销/审批表单）；其余 160+ 存量表单按业务迭代渐进迁入，新表单统一走凭证栅格。

## 备选方案

- **保留 `FlowNodeDrawer` 为右侧抽屉或保留 `variant="drawer"` 开关**：需长期维护双套布局与测试契约，破坏全站弹窗心智一致。
- **沿用现有 `dialog`（`px-8` 留白、`21px` 大标题、无顶栏底线）或拆成多张独立小栅格卡片**：chrome 与留白占比过高，信息密度不达企业级工作台要求。
- **将 `Drawer.vue` 全局重命名为 `OaModal.vue` 或新建一套独立表单组件弃用旧件**：会引发 262 处导入、门禁脚本、90 个测试文件震荡，且把 `OaSelect` 等在 85 处列表筛选栏复用的搜索/`quickAdd` 逻辑拆成两份维护。
- **一次性全量重写 160+ 存量表单弹窗**：改动面过大且各表单含复杂联动校验，回归风险不可控。

## 影响与后果

- 取代 ADR 0021 第 5 条中的「`Drawer.vue` 三态（`drawer / dialog / modal`）」保留项；`Drawer.vue`、`SettleWideModal.vue`、`BaseOperatingTaskDetailDrawer.vue`、`ProjDailyModal.vue`、`ProjDailyTab.vue`、`web/portal/src/views/settle/` 3 处自绘弹窗，以及 `drawer-shell.test.ts`、`daily-dialog.test.ts`、`settle-wide-modal-shell.test.ts` 等守卫测试需按本契约同步更新。
- 后续实施时应同步更新 `docs/样式tokens.md` 与 `web/.agents/rules/红线总纲.md` 中「右侧抽屉」措辞为「高密居中弹窗」。
