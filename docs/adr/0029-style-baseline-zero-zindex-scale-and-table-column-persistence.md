# 全站样式审计零基线、语义层级令牌与表格列宽持久化

承接 `ADR 0028`（筛选域全站收编、列表自适应排版、模块色表格与基础控件交互契约），Web 主站基础底座已完成升级，但 `web/tests/style-audit.baseline.json` 仍冻结了 9 类存量视觉与结构债务；`Teleport to="body"` 引入后，18 个组件内散落的硬编码 `z-index` 存在互相遮挡隐患；表头拖拽列宽目前仅存于组件内存，刷新或切页即丢失。

本 ADR 固化下一轮 Web 主站优化的全部架构决定：

## 决定

1. **优化范围聚焦 Web 主站**：
   - 本轮集中清零 Web 主站存量一致性债务并深化表格与浮层体验；`app/` 移动端与供应商门户（`portal/`）保持独立，不纳入本轮改造。
2. **静态审计基线全量清零（9 类全清，全仓零例外）**：
   - 一次性清零 `web/tests/style-audit.baseline.json` 中的全部 9 类存量债务（`ctrl.no-native-date-input`、`handwritten-search`、`page.kanban-tab`、`table-card-padding`、`page.btn-sunk`、`ctrl.z-index`、`page.tree-sign`、`page.list-pane`、`count-outside-pager`），并将对应规则全部升级为硬门禁（`hard`），实现全仓零基线、零豁免。
   - **手写搜索框（`handwritten-search`）分类归位**：页面级列表面板的搜索统一收口至左侧 `FilterRail`；弹窗、抽屉及树形导航面板内的独立搜索统一换用标准 `OaSearch` 组件（弹窗不接管主页面左栏）。
3. **6 档语义层级令牌（`z-index` Scale）**：
   - 在 `web/src/assets/main.css` 的 `@theme` 中统一定义 6 档语义层级令牌，替换全站 18 个组件中的散落硬编码 `z-[...]`，并由 `ctrl.z-index` 硬门禁守护：
     - `--z-sticky: 20`（吸顶表头 / 冻结列）
     - `--z-chrome: 30`（顶栏 / 侧栏 / 筛选栏）
     - `--z-popover: 40`（普通内联下拉 / 悬浮提示）
     - `--z-modal: 50`（居中弹窗 / 抽屉）
     - `--z-modal-popover: 60`（`Teleport to="body"` 下拉 / 日期 / 右键菜单）
     - `--z-toast: 70`（确认框 / 全局 Toast）
4. **表格列宽持久化与重置**：
   - `OaTable` 拖拽调整后的列宽按「当前路由路径 + 表格标识」自动存入 `localStorage`（仅持久化用户手动拖过的列，不改后端表结构）。
   - 双击表头列宽拖拽线还原该列默认宽度；仅当当前表存在自定义列宽时，在 `TablePager` 页脚右侧显示「重置列宽」按钮，点击一键清空并恢复默认列宽。
5. **与上一轮（ADR 0028）的分支衔接**：
   - 先完成上一轮集成分支 `feat/filter-rail-table-controls-polish` 的收口（工单 11 提交合入、`code-review` 与交付打包），再基于其合并后的干净基线新开分支实施本轮改动。

## 理由与否掉的方案

- **否掉「同步改造门户/移动端」**：主站基线未归零前分散战线会拉长回归面，优先把 Web 主站打磨至全仓零例外收益最高。
- **否掉「只清部分基线或保留最后 3 类 7 处小尾巴」**：全部 9 类均规模可控，一次性清零才能彻底退役历史基线豁免文件，后续新增违规直接红灯阻断。
- **否掉「所有手写搜索框原地换 `OaSearch`」或「弹窗接管左栏」**：原地保留会破坏「主页面筛选统一看左侧」的心智；弹窗接管左栏则会污染底页筛选状态。
- **否掉「极简 3 档或仅改 Drawer/Popover 两个硬编码值」**：`Teleport to="body"` 使多类浮层共享根叠放上下文，6 档正好与本仓真实叠放层次一一对应且留有排查间隔。
- **否掉「列宽不持久化 / 常驻右上角按钮 / 后端存表」**：切页即丢会削弱拖拽列宽价值；常驻按钮增加无用视觉噪音；后端存表引入不必要的接口与 schema 变更。
- **否掉「直接在上一轮分支叠加两轮改动」**：单分支 diff 过大会导致代码审查失焦，分段收口边界更清晰。

## 影响

- `web/src/assets/main.css` 新增 `--z-*` 6 档语义令牌，同步更新 `docs/样式tokens.md`。
- `OaTable.vue`、`TablePager.vue` 扩展列宽 `localStorage` 读写、双击还原与页脚条件重置入口。
- 涉及 9 类基线的约 45 个主站组件/视图完成替换与收口，`web/tests/style-audit.baseline.json` 清零，`web/tools/style-audit/rules/` 对应规则升级为 `hard`。
