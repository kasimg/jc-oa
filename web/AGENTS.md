# AGENTS.md — web（嘉创科技 OA 前端）

> jc-oa 前端子树（Vue3 + TS + Vite 主站 + `portal/` 供应商门户）；后端 `../server/`，跨端环境与分支硬约束见 `../AGENTS.md`。

## 命令

```
pnpm install
bash ../scripts/dev.sh start web      # 主站 5174（唯一启停入口，并行加 --slot 2|3）
bash ../scripts/dev.sh start portal   # 供应商门户 5175（vite.portal.config.ts）
bash ../scripts/dev.sh status         # 查看全部槽位；任务完成后保持 dev server 运行
pnpm build    # vue-tsc --noEmit + 主站 build + 门户 build
pnpm lint     # eslint，0 warning 硬门禁
pnpm test     # vitest run（含 arch-guard / toast-t5 / drawer-reset-guard 等守卫）
```

## 架构与关键边界

- **菜单即路由**：侧边栏菜单唯一来源 `src/menus.ts`；`src/router/index.ts` 为 history 模式（勿改 hash），`/` 与 `/dashboard` 重定向 `/mine`（旧工作台已退役）。
- **设计令牌与样式**：`src/assets/main.css` 的 `@theme` 定义全部变量，规范与组件判定见 `docs/样式tokens.md` 及 `/lab`。
- **数据层单源 `src/data/`**：缺省走真 API（`/api` → 8083），`VITE_API_DOMAINS=mock` 仅作回归降轨。读面一律走各域 `GET /api/<readKey>`（壳 `{rows, hiddenColumns}`，聚合 bootstrap 已退役）；信封判码唯一入口 `src/data/helpers.ts`（`unwrap`/`unwrapRow`/`unwrapVoid`/`assertApiOn`）。
- **权限事实源**：写按钮显隐只做后端 `resolved.can` 纯映射（`src/stores/auth.ts` 的 `hasPoint`/`hasAnyPoint`），前端不做权限推理。权限验收必须走真实 API/DB/角色会话；`db/reset-dev.sh` 会冲掉 UI 临时授权，改默认权限须改 seed + 同批 UPDATE。`src/data/system.ts` 的 `PERM_ROWS`/`PERM_COLS` 仅为静态只读装饰。
- **双子应用**：`portal/` 为供应商门户（仅首页/我的项目/结算与对账/我的资料 4 页，无产量填报）；员工自助（`/my-attendance` `/my-requests` `/my-payslip` + 公开入职页 `/entry/:token`）已并入主站。

## 写操作弹窗唯一配方（coding-write-modal）

参照真实样板 `src/components/BankManualModal.vue` + `src/data/banks.ts`（`manualAddFlow`），脚手架 `node tools/gen-modal.mjs`：

- **data 层**：出参 `Promise<void>`（或回实体），失败一律 `throw new Error(人话)`，禁 `{ ok, message }`；401/403 文案由 `src/api/http.ts` 单点给出。
- **视图层**：壳一律 `Drawer` + `useFormDirty`（`:dirty`/`:busy`）+ `useResetOnOpen`（二次打开重置初值，编辑回填写在 factory 内）+ 自持 `busy` 守卫；写反馈唯一出口 `submitWithToast(act, okMsg)`，返回 `true` 才关窗/emit；格式/必填闸走 `@/biz/validators`，业务规则留后端。

## 关键业务口径与已知坑（勿当 bug 改回）

- **结算与审批**：结算支出计入时点为「支付成功」（终态不反冲）；「待商务审批」节点普通审批人须在项目商务负责人名单内（驳回另按驳回权限）；flow 引擎已退役，审批统一走 approval 域。
- **供应商价格**：区间时间线（日粒度闭区间不重叠），结算未命中区间时定价留空「待定」+ 行内红字但**不拦截提交**；邀约链接为 7 天一次性 token，供应商自设密码。
- **收款与开票**：客户编辑抽屉的开票成组校验只复查被改动行，未改动存量行放行（原站存量档含缺税号数据）。
- **验收与走查**：`pnpm walk`（`tests/walk.mjs`，基于 `tools/gen-map.mjs` 路由清单）与 `tests/walk-portal.mjs` 做黑盒逐页走查；桌面 1280×800 优先。
- **规范与门禁**：人工规则见 `web/.agents/rules/红线总纲.md`，机器规则见 `harness/rules/web.json`。`eslint` 关闭了 `vue/multi-word-component-names`（views 统一 `<name>/index.vue`）；注释与文档一律中文。
