-- =====================================================================
-- V360__reconcile_diff_permissions.sql — 逐票差异核对权限点与读键字段脱敏 (reconcile ticket 07)
--   * 新增 act 功能点 (挂 page:ar): act:reconcile.explain (商务/财务填写差异说明/重新核对),
--     act:reconcile.confirm (仅财务/管理员最终确认差异, 商务不可确认);
--   * 角色载体 sysadmin.role 幂等追加: business 基线授 explain, finance 基线授 explain+confirm,
--     admin 角色两枚全授; 与 server/db/seed/auth.sql 尾部 §28 同值 (V48 双写纪律);
--   * 读键 reconInvoiceDiffs 金额类字段沿用 fieldAcl 金额 HIDE 登记, 为 money 基线补 VISIBLE。
-- =====================================================================

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, '填写结算开票差异说明 / 重新核对', 2, NULL, NULL, 'act:reconcile.explain', NULL, 10, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:ar'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:reconcile.explain');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, '确认结算开票差异', 2, NULL, NULL, 'act:reconcile.confirm', NULL, 11, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:ar'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:reconcile.confirm');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.deleted = FALSE
   AND (
     (r.role_key = 'admin' AND m.perms IN ('act:reconcile.explain', 'act:reconcile.confirm'))
     OR (r.role_key = 'business' AND m.perms = 'act:reconcile.explain')
     OR (r.role_key = 'finance' AND m.perms IN ('act:reconcile.explain', 'act:reconcile.confirm'))
   )
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:reconcile.explain"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('business', 'finance', 'admin')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT (f.data->'points') @> '["act:reconcile.explain"]'::jsonb;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:reconcile.confirm"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('finance', 'admin')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT (f.data->'points') @> '["act:reconcile.confirm"]'::jsonb;

UPDATE sys_field_data SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
  "reconInvoiceDiffs.invoiceAmount":"VISIBLE","reconInvoiceDiffs.linkedAmount":"VISIBLE",
  "reconInvoiceDiffs.diffAmount":"VISIBLE","reconInvoiceDiffs.confirmedDiff":"VISIBLE",
  "reconInvoiceDiffs.snapshots":"VISIBLE"}'::jsonb)
WHERE biz_object IN (
  'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
  'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance', 'sysadmin.field_acl_base.gm',
  'sysadmin.field_acl_base.pdirector', 'sysadmin.field_acl_base.odirector');
