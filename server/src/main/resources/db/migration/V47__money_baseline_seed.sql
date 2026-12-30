-- R1 翻案走查反馈刀 (2026-10-16): FieldAclRules 废除 money 短路第 0 层, 层序改
-- 「角色覆盖 > 基线默认 > 登记默认」, source 值不再含 money —— 所有角色所有登记字段都可配
-- (财务亦可隐藏/掩码余额, 配置不再有压不过的层)。
--   money 档角色原来对 HIDE 登记金额字段的「恒可见」全靠短路层; 本批把同语义搬进基线默认层
--   (设计稿 field-acl-registry R1 落档原文自警「漏配=财务失明」, 故短路废除必须与基线承接同批):
--   六个 money 基线 (BASES money=true: business/pdirector/bdirector/gm/finance/admin) 对
--   全部 HIDE 登记且非 moneyExempt 的 16 键录 VISIBLE。moneyExempt 四键 (reimbursements/
--   settleApplies/settleBills 的 HIDE 登记) 登记默认态已折算 VISIBLE, 不需基线条目。
--   非 money 档 (pm/hr/supplier/employee) 不录, 语义不变; pm 既有行 (V45 keep-ap) 不在本批。
--   幂等: UPDATE 为 fields 级 jsonb 合并 (可重放); INSERT 走 ON CONFLICT DO NOTHING。无 DELETE。

INSERT INTO sys_field_data (biz_object, biz_id, data)
VALUES ('sysadmin.field_acl_base.pdirector', 0, '{"fields":{
  "bankAccounts.balance":"VISIBLE","bankFlows.amount":"VISIBLE","contracts.amount":"VISIBLE",
  "costs.amount":"VISIBLE","customers.ar":"VISIBLE","invoices.amount":"VISIBLE","invoices.tax":"VISIBLE",
  "projects.ap":"VISIBLE","projects.ar":"VISIBLE","receivables.amount":"VISIBLE","receivables.tax":"VISIBLE",
  "suppliers.amount":"VISIBLE","suppliers.capital":"VISIBLE","suppliers.lastRevenue":"VISIBLE",
  "suppliers.revShare":"VISIBLE","suppliers.tax":"VISIBLE"}}'::jsonb)
ON CONFLICT (biz_object, biz_id) DO NOTHING;

UPDATE sys_field_data SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
  "bankAccounts.balance":"VISIBLE","bankFlows.amount":"VISIBLE","contracts.amount":"VISIBLE",
  "costs.amount":"VISIBLE","customers.ar":"VISIBLE","invoices.amount":"VISIBLE","invoices.tax":"VISIBLE",
  "projects.ap":"VISIBLE","projects.ar":"VISIBLE","receivables.amount":"VISIBLE","receivables.tax":"VISIBLE",
  "suppliers.amount":"VISIBLE","suppliers.capital":"VISIBLE","suppliers.lastRevenue":"VISIBLE",
  "suppliers.revShare":"VISIBLE","suppliers.tax":"VISIBLE"}'::jsonb)
WHERE biz_object IN (
  'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
  'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance', 'sysadmin.field_acl_base.gm');
