# 数据域零漂移修复：按改造前基线恢复全部种子角色可见数据

并入 `feat/retire-role-row-scope`（ADR 0027）后，核查发现部分种子角色的默认可见数据相对改造前（`aa8962fae^1`）发生收窄、换口径或放宽，与 ADR 0027「存量种子角色升级后默认可见数据与基线一致」的承诺不符。我们决定以改造前基线为准做零漂移修复，覆盖全部 14 个种子角色（12 标准角色 + assetadmin + approval_staff），而不是接受新页签点口径下的漂移。

## 决策细则

- 项目页签点按旧 `data_scope`/`BASES[*].scope` 补齐：business、hr 补 `act:project.tab.all`；pa、employee、assetadmin、approval_staff 补 `act:project.tab.pm` + `act:project.tab.member` + `act:project.tab.assistant`（旧四组并集；approval_staff 经 V187 已收窄为 `data_scope=5`）。
- 合同 / 报销 / 结算申请：老读口与分签端点统一回旧「关联项目」规则（合同 = `projectIds` ∩ 可见项目；报销 = `proj` ∈ 可见项目；结算申请 = `proj` ∈ 可见项目）。无 `all` 点角色的分签返回旧可见集；有 `all` 点角色保留 owner / 本人发起 / biz 筛选签。
- 结算单：无 `act:settle.bill.all` 时回退旧「项目可见集」裁行；旧全量角色持 `act:settle.bill.all`，旧 mine 类角色（pm/pa/employee/assetadmin/approval_staff）持 `act:settle.bill.biz` 仅作分签入口。
- 非项目全量点补齐：hr 补 `act:settle.record.all`。无 all 点角色的分签入口点：pm、pa、employee、assetadmin、approval_staff 补 `act:settle.bill.biz`；assetadmin、approval_staff 补 `act:contract.tab.owner`、`act:reim.tab.mine`。
- `pricingHistory` 恢复旧整键拦截（base=employee 类角色与 hr 整键 `rows=null`）；business 在 `reconcileExceptions` 保留旧商务特判。
- `urgeLogs` 恢复旧口径（持 `act:project.tab.all` 全量，其余内部角色整键 `rows=null`，不走项目字段过滤）。
- `customers`/`custMap` 对 pm/pa/employee 保留 `rows=[]`；持「全部」点的角色页面默认落「全部」签。
- 先写锁改造前期望的对拍测试（红）再修到绿；撤点不生效（`sys_role_menu` 残点被 `PointGate.heldPoints` 并回）另开一票。

## 否掉的方案

- 接受新页签点口径、只修实现 bug：违背 ADR 0027 的零漂移承诺，存量角色可见数据变化未经批准。
- 仅恢复老读口、分签端点保留新语义：页面已默认走分签端点，角色首屏仍漂移。
- 不补点表、让 `ProjectTabScopeRules` 对无 `all` 角色回退旧 `People.mine` 判据：破坏页签权限点驱动的单一裁行模型。
