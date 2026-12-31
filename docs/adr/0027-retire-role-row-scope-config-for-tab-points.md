# 退役角色级数据行范围配置，全面改由页签权限点与业务关系裁行

此前系统在 `permission-policy.json` 中对 20 个项目/财务/结算读键维护了 `scope: "mine"` 与 `projectScopeKeys`，并对 5 个非供应商读键写死了 `denyBases`、对 6 个读键写死了 `readRoles`，由 `sys_role.data_scope` 和 `BASES[*].scope` 隐式决定行范围。这种隐藏配置与权限树双轨并存，既不直观，也直接阻碍后续「一个账号支持多角色」演进。我们决定整体退役角色级行范围与基线读拦截配置，将全仓项目/客户/合同/报销/财务/结算读键收口为 `projectTabs` / `mySettleApplies` 同款的「服务端显式页签筛选（`serverFiltered`）+ 权限点驱动」。

## 决策细则

- **改造边界（仅退役角色侧配置）**：
  - 退役 `sys_role.data_scope`、`BASES[*].scope`、`permission-policy.json` 中的 `scope: "mine"`、`projectScopeKeys`、非供应商 `denyBases`（`customers`、`custMap`、`inquiries`、`pricingHistory`、`settleSupplierBalances`）以及写死的 `readRoles`（`assetItems/Logs/Repairs/Warn`、`coAccounts`、`bankFlows`）。
  - `ReadGate` 仅保留登录态校验、外部供应商 `self` 白名单与字段 ACL（`HIDE` / `MASK` / `VISIBLE`）。
  - 保留账号级「组织数据域」（`sys_user.data_scope`，人事/考勤/薪酬/招聘/资产）、账号级「基地访问范围」（`base_user_scope`，见 `ADR 0016`）与角色级「工作汇报部门范围」（`reportDeptIds`）。
- **硬红线：所有「全部」视角必须挂显式权限点**：
  - 全仓任何列表/台账的「全部」页签（及等价的全量可见路径）都必须绑定显式权限点，禁止仅凭页面菜单权限对所有人默认开放全量数据。
- **各核心台账页签与权限点划分**：
  - **项目（`projects` / `projectTabs`）**：沿用既有 5 签（`pm` / `biz` / `member` / `assistant` / `all`）与对应 5 个权限点。
  - **结算申请（`settleApplies` / `mySettleApplies`）**：沿用既有 4 签（`mine` / `pending` / `biz` / `all`），其中「全部」由 `act:settle.record.all` 控制。
  - **客户（`customers`）**：拆为 `biz`（我负责的商务，匹配 `bizOwners`/`bizOwner`）与 `all`（全部），各挂独立权限点（`act:customer.tab.biz`、`act:customer.tab.all`）。
  - **合同（`contracts`）**：拆为 `owner`（我负责的，匹配 `owner`）与 `all`（全部），各挂独立权限点（`act:contract.tab.owner`、`act:contract.tab.all`）。
  - **结算单（`settleBills`）**：结算单由供应商发起，主站无「我生成的」场景，拆为 `biz`（我负责的商务项目关联结算单）与 `all`（全部），「全部」挂独立权限点 `act:settle.bill.all`（`biz` 随独立点或结算单页签点授权）。
  - **报销（`reimbursements`）**：拆为 `mine`（我发起的，匹配 `userId`）与 `all`（全部），各挂独立权限点（`act:reim.tab.mine`、`act:reim.tab.all`）。
  - **其余 14 个纯项目衍生财务/应收/对账/经营/计价台账**（`projectForecast`、`invoices`、`receipts`、`receivables`、`expenses`、`finCashExpense`、`costs`、`pricingHistory`、`reconInvoiceDiffs`、`reconcileExceptions`、`reconcileLedger`、`operatingOverview`、`settlePayableRows`、`urgeLogs`、`bizTimeline`）：持有对应全量权限点（如本域全量点或 `act:project.tab.all`）看全部，否则只看当前用户在项目页签权限下可见项目关联的行；页面按需提供筛选标签。
- **老读口与写闸同源**：
  - 供下拉、详情、看板、AI 复用的非分签读口（如 `/api/projects`、`/api/settleApplies`、`/api/customers`、`/api/settleBills`）与分签读口同源：持有 `all` 点则全量，否则取当前账号已持有的各个人签可见行并集；供应商会话继续走 `self` 白名单不变。
  - 原先依赖 `ScopeRules.touchable` / `insertAllowed` 的项目、项目预测、结算申请、商务退回等写闸，同步改为「持有对应全量权限点 ∪ 命中业务关系」判定，守住读写同源。
- **改造前基线与回归测试先行**：
  - 动手改业务代码前，先输出《当前权限与数据行范围基线》文档，并落地覆盖 12 个标准角色 × **客户、项目、结算申请、结算单**（含关键财务/应收读键、写闸与供应商隔离）的集成回归测试；改造后用同一套测试逐角色对拍，确保存量可见数据零意外漂移。

## 否掉的方案

- **在 `ReadGate` 中继续保留 `scope: "mine"` 并按多角色取最宽合并**：无法根除权限树与 `permission-policy.json` 双轨配置的暗坑，且粗粒度「相关项目」无法满足按业务角色视角（负责/商务/成员/发起/待审）独立授权的诉求。
- **结算单设「我生成的（`mine`）」页签**：结算单由供应商侧发起生成，主站内部员工不存在「我生成的结算单」业务视角，设该签属伪需求。
- **纯项目衍生 14 个财务/应收/对账/经营台账拆成 14 套独立多签权限点，或有菜单即看全量**：前者导致权限树膨胀失控，后者会导致仅能看自己项目的角色在衍生台账越权看到他人项目数据。
- **一并退役账号级组织数据域与基地访问范围**：人事花名册/薪酬按部门子树隔离、基地经营按兼管基地隔离（`ADR 0016`）均属真实组织边界，无简单单据人员字段可替代。
- **废除老读口、全站改调分签接口**：AI 查询、看板、下拉和跨模块写闸高度复用老读口，让老读口按已持页签并集同源收口最稳妥。

## 后果

- 存量种子角色（12 个标准角色）须在迁移脚本与 `db/seed/auth.sql` 中按改造前可见范围双写补齐新增页签权限点，确保升级后各角色默认可见数据与基线一致。
- 后续推进「一个账号支持多角色」（`ADR 0026`）时，不再存在角色级 `data_scope`、`BASES[*].scope` 与非供应商 `denyBases` 的跨角色冲突。
