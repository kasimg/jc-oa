-- =====================================================================
-- V364__reconcile_ledger.sql — 项目月度对账台账菜单与字段基线 (reconcile ticket 08)
--   * 菜单两行挂财务 grp:G2: menu:reconcile (path=reconcile, 项目月度对账台账) + page:reconcile;
--     admin 两行显式授, 内部角色 2/3/5-12 默认勾 menu, 载体 sys_field_data 幂等追加 menu:reconcile;
--     与 server/db/seed/auth.sql 尾部 §27 同值 (V48 双写纪律)。
--   * fieldAcl 基线: reconcileLedger 客户侧金额 (项目应收/我方开票/客户回款/客户差额与结余) 与客户全称
--     登记 HIDE; 七个 money 基线 (business/bdirector/admin/finance/gm/pdirector/odirector) 录 VISIBLE,
--     pm/employee/hr 吃默认 HIDE (仅执行侧金额 VISIBLE 可见)。
-- =====================================================================

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '项目月度对账台账', 1, 'reconcile', 'reconcile/index', 'menu:reconcile', 'book-open', 66, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G2'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:reconcile');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '项目月度对账台账页（五项指标与来源下钻）', 1, NULL, NULL, 'page:reconcile', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:reconcile'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:reconcile');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:reconcile', 'page:reconcile')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.id IN (2, 3, 5, 6, 7, 8, 9, 10, 11, 12) AND r.deleted = FALSE
   AND m.perms = 'menu:reconcile'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["menu:reconcile"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:reconcile"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
     "reconcileLedger.customerName":"VISIBLE",
     "reconcileLedger.projectReceivable":"VISIBLE",
     "reconcileLedger.ourInvoiced":"VISIBLE",
     "reconcileLedger.customerReceived":"VISIBLE",
     "reconcileLedger.customerSettleMinusPaid":"VISIBLE",
     "reconcileLedger.receivedMinusPaid":"VISIBLE",
     "reconcileLedger.dualDiff":"VISIBLE",
     "reconcileLedger.projectBalance":"VISIBLE"}'::jsonb, TRUE)
 WHERE biz_object IN (
   'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
   'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance',
   'sysadmin.field_acl_base.gm', 'sysadmin.field_acl_base.pdirector',
   'sysadmin.field_acl_base.odirector');
