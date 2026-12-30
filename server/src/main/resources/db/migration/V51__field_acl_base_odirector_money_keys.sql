-- 批1 遗漏补刀 (T-507 终验抓到): BASES 常量补登记 odirector 后, V47 的 money 档 16 键
-- VISIBLE 只覆盖旧六基线 (business/pdirector/bdirector/finance/admin + gm 的 UPDATE 名单),
-- odirector 基线行 (V50) 仅含 customers.short → 对 16 个 HIDE 登记金额键回落失明, 与总经办
-- 不同档。本刀照 V47 同键集对 odirector 做 fields 级 jsonb 合并, 使运营总监与总经办完全
-- 同档 (手册 T-507 口径)。幂等: jsonb 合并可重放; 无 DELETE; 行由 V50 保证存在。
UPDATE sys_field_data SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
  "bankAccounts.balance":"VISIBLE","bankFlows.amount":"VISIBLE","contracts.amount":"VISIBLE",
  "costs.amount":"VISIBLE","customers.ar":"VISIBLE","invoices.amount":"VISIBLE","invoices.tax":"VISIBLE",
  "projects.ap":"VISIBLE","projects.ar":"VISIBLE","receivables.amount":"VISIBLE","receivables.tax":"VISIBLE",
  "suppliers.amount":"VISIBLE","suppliers.capital":"VISIBLE","suppliers.lastRevenue":"VISIBLE",
  "suppliers.revShare":"VISIBLE","suppliers.tax":"VISIBLE"}'::jsonb)
WHERE biz_object = 'sysadmin.field_acl_base.odirector';
