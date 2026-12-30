-- =====================================================================
-- V339__hr_leave_manage_grant.sql — 假期管理配置与余额维护权限点挂 hr
--
--   病根: 假期管理写端点统一挂 @RequiresPoint("attendance.leave.manage") 或
--   "attendance.balance.edit", permission-policy 仅 bases=["admin"]; hr 角色载体只有旧
--   act:leave.quota/act:leave.autoquota 等 (无新点) → 人事角色编辑假期方案/假种/余额 403。
--   本迁移补目录点 act:attendance.leave.manage + act:attendance.balance.edit (挂 page:hrleave),
--   sys_role_menu 授 hr/admin + 载体 points 追加; 与 server/db/seed/auth.sql §22 同值双写;
--   幂等只增, 生产 Flyway-only 只跑本迁移。
-- =====================================================================

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '维护假期配置与方案', 2, 'act:attendance.leave.manage', 40 FROM sys_menu p
 WHERE p.perms = 'page:hrleave'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:attendance.leave.manage');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '维护假期余额额度', 2, 'act:attendance.balance.edit', 41 FROM sys_menu p
 WHERE p.perms = 'page:hrleave'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:attendance.balance.edit');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('hr', 'admin') AND r.deleted = FALSE
   AND m.perms IN ('act:attendance.leave.manage', 'act:attendance.balance.edit')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         (f.data->'points') || '["act:attendance.leave.manage","act:attendance.balance.edit"]'::jsonb,
         TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key IN ('hr', 'admin')
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:attendance.leave.manage","act:attendance.balance.edit"]'::jsonb;