-- =====================================================================
-- V371__reconcile_exceptions_menu.sql — 跨月对账异常与待办中心菜单与字段基线 (reconcile ticket 10)
--   * 菜单两行挂财务 grp:G2: menu:reconcileexceptions (path=reconcileexceptions, 对账异常中心) +
--     page:reconcileexceptions; admin 两行显式授, 内部角色 2/3/5-12 默认勾 menu, 载体
--     sys_field_data 幂等追加 menu:reconcileexceptions; 与 server/db/seed/auth.sql §30 同值 (V48 双写纪律)。
--   * fieldAcl 基线: reconcileExceptions 客户侧金额 (发票/关联/差额/确认差额/应收/结算/累计客户结算/超支),
--     客户全称与确认快照登记 HIDE; 七个 money 基线录 VISIBLE, pm/employee/hr 吃默认 HIDE;
--     执行侧金额 (申请/结算单/已付/未付/累计实付) 登记 VISIBLE。
--   * 无表结构变更: 约定回款日用 fin_receivable.due_on 既有列, 开票时可选写 dueOn;
--     无 due_on 的应收单仅列账期内待办, 不按开票日或账期天数推算逾期。
-- =====================================================================

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '对账异常中心', 1, 'reconcileexceptions', 'reconcileexceptions/index',
       'menu:reconcileexceptions', 'alert-triangle', 67, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G2'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:reconcileexceptions');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '对账异常中心页（跨月待办与异常处理）', 1, NULL, NULL, 'page:reconcileexceptions', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:reconcileexceptions'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:reconcileexceptions');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:reconcileexceptions', 'page:reconcileexceptions')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.id IN (2, 3, 5, 6, 7, 8, 9, 10, 11, 12) AND r.deleted = FALSE
   AND m.perms = 'menu:reconcileexceptions'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["menu:reconcileexceptions"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:reconcileexceptions"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
     "reconcileExceptions.customerName":"VISIBLE",
     "reconcileExceptions.invoiceAmount":"VISIBLE",
     "reconcileExceptions.linkedAmount":"VISIBLE",
     "reconcileExceptions.diffAmount":"VISIBLE",
     "reconcileExceptions.confirmedDiff":"VISIBLE",
     "reconcileExceptions.receivableAmount":"VISIBLE",
     "reconcileExceptions.settleAmount":"VISIBLE",
     "reconcileExceptions.customerSettledAmount":"VISIBLE",
     "reconcileExceptions.overAmount":"VISIBLE",
     "reconcileExceptions.snapshots":"VISIBLE"}'::jsonb, TRUE)
 WHERE biz_object IN (
   'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
   'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance',
   'sysadmin.field_acl_base.gm', 'sysadmin.field_acl_base.pdirector',
   'sysadmin.field_acl_base.odirector');
