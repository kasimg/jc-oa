-- =====================================================================
-- V392__settle_apply_delete.sql — 结算申请删除权限点 (2026-12-26)
--   新增可配置权限点 act:settle.delete（结算申请/结算单页下「删除结算申请」），
--   用于提交后结算申请删除；草稿删除沿用既有 act:settle.apply。
--   默认只授予 admin，其余角色由权限配置页按需授予。幂等可重放。
-- =====================================================================

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '删除结算申请', 2, 'act:settle.delete', 13, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:settle'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:settle.delete');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms = 'act:settle.delete'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:settle.delete"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key = 'admin'
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:settle.delete"]'::jsonb;
