-- =====================================================================
-- V388__operating_overview_analytics__operating_overview_analytics.sql — 经营总览与多维经营分析权限目录与字段基线 (ticket 08)
--   * 只读分析面: 读键 operatingOverview (总览项目行/汇总, scope=mine 项目并集裁行) 与
--     operatingAnalysis (多维分析, scope=serverFiltered 服务内裁行), 供应商门户整键不发;
--     字段级客户侧金额/收入预估/预计结余/供应商实际未付/待归属公共费用 HIDE (默认仅七个 money 基线可见),
--     执行侧金额 VISIBLE.
--   * 菜单两行挂财务 grp:G2: menu:operating (path=operating, 经营总览) + page:operating;
--     admin 两行显式授, 内部角色 2/3/5-12 默认勾 menu, 载体 sys_field_data 幂等追加 menu:operating;
--     与 server/db/seed/auth.sql 尾部 §36 同值 (V48 双写纪律)。本票仅后端读面, 不新增写点。
--   * 幂等: 菜单/授权/载体/字段基线幂等追加, 重放不重复。
-- =====================================================================

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '经营总览', 1, 'operating', 'operating/index', 'menu:operating', 'bar-chart-2', 68, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G2'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:operating');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '经营总览页（四段并列与多维经营分析）', 1, NULL, NULL, 'page:operating', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:operating'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:operating');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:operating', 'page:operating')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.id IN (2, 3, 5, 6, 7, 8, 9, 10, 11, 12) AND r.deleted = FALSE
   AND m.perms = 'menu:operating'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["menu:operating"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:operating"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
     "operatingOverview.customerName":"VISIBLE",
     "operatingOverview.customerReceived":"VISIBLE",
     "operatingOverview.customerUnreceived":"VISIBLE",
     "operatingOverview.dualDiff":"VISIBLE",
     "operatingOverview.expectedBalanceAmount":"VISIBLE",
     "operatingOverview.ourInvoiced":"VISIBLE",
     "operatingOverview.overdueAmount":"VISIBLE",
     "operatingOverview.pendingExpenseAmount":"VISIBLE",
     "operatingOverview.pendingExpenseCashPaid":"VISIBLE",
     "operatingOverview.projectBalance":"VISIBLE",
     "operatingOverview.projectReceivable":"VISIBLE",
     "operatingOverview.publicExpenseAmount":"VISIBLE",
     "operatingOverview.publicExpenseCashPaid":"VISIBLE",
     "operatingOverview.resultState":"VISIBLE",
     "operatingOverview.resultStateText":"VISIBLE",
     "operatingOverview.revenueConfirmedAmount":"VISIBLE",
     "operatingOverview.revenueDeviationAmount":"VISIBLE",
     "operatingOverview.revenueLatestAmount":"VISIBLE",
     "operatingOverview.revenueOriginalAmount":"VISIBLE",
     "operatingOverview.revenueRemainingAmount":"VISIBLE",
     "operatingOverview.supplierActualUnpaid":"VISIBLE",
     "operatingOverview.supplierBillUnpaidBalance":"VISIBLE",
     "operatingOverview.supplierFormedUnpaid":"VISIBLE",
     "operatingOverview.supplierPaidCash":"VISIBLE",
     "operatingOverview.supplierPartialRemaining":"VISIBLE",
     "operatingOverview.supplierUnbilledSettled":"VISIBLE",
     "operatingAnalysis.customerName":"VISIBLE",
     "operatingAnalysis.customerReceived":"VISIBLE",
     "operatingAnalysis.customerUnreceived":"VISIBLE",
     "operatingAnalysis.dualDiff":"VISIBLE",
     "operatingAnalysis.expectedBalanceAmount":"VISIBLE",
     "operatingAnalysis.expenseAmount":"VISIBLE",
     "operatingAnalysis.ourInvoiced":"VISIBLE",
     "operatingAnalysis.overdueAmount":"VISIBLE",
     "operatingAnalysis.projectBalance":"VISIBLE",
     "operatingAnalysis.projectReceivable":"VISIBLE",
     "operatingAnalysis.revenueDeviationAmount":"VISIBLE",
     "operatingAnalysis.revenueLatestAmount":"VISIBLE",
     "operatingAnalysis.supplierActualUnpaid":"VISIBLE",
     "operatingAnalysis.supplierPaidCash":"VISIBLE"}'::jsonb, TRUE)
 WHERE biz_object IN (
   'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
   'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance',
   'sysadmin.field_acl_base.gm', 'sysadmin.field_acl_base.pdirector',
   'sysadmin.field_acl_base.odirector');
