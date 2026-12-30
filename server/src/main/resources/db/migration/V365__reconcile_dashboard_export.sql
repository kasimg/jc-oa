-- =====================================================================
-- V365__reconcile_dashboard_export.sql — 对账看板导出写点 (reconcile ticket 09)
--   * 新增 act:reconcile.export 挂 page:reconcile; admin 显式授, 内部角色 2/3/5-12 默认授;
--     载体 sys_field_data points 追加 act:reconcile.export (权威轨) + sys_role_menu 双轨同批;
--     与 server/db/seed/auth.sql 尾部 §29 同值 (V48 双写纪律), 重放幂等.
--   * 只新增写点, 不新增读键/字段基线: 导出复用 reconcileLedger 读闸 (范围裁行+字段脱敏)
--     与 settleSupplierBalances 读键权限; 无点角色写闸 403, 供应商会话服务端拒绝.
-- =====================================================================

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '导出对账看板当前筛选结果', 2, 'act:reconcile.export', 231
  FROM sys_menu p
 WHERE p.perms = 'page:reconcile'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:reconcile.export');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.id IN (1, 2, 3, 5, 6, 7, 8, 9, 10, 11, 12) AND r.deleted = FALSE
   AND m.perms = 'act:reconcile.export'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
                        (f.data->'points') || '["act:reconcile.export"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.id IN (1, 2, 3, 5, 6, 7, 8, 9, 10, 11, 12)
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:reconcile.export"]'::jsonb;
