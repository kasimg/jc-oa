-- =====================================================================
-- V338__hr_personnel_employee_edit_grant.sql — 人事员工档案编辑权限点挂 hr
--
--   病根: personnel 域员工写端点统一挂 @RequiresPoint("personnel.employee.edit"),
--   permission-policy 格 bases=["admin"]; 人事角色 (hr) 载体只有旧 act:hr.edit
--   (无任何端点消费) → 人力资源总监账号 (hr 角色) 编辑员工信息 403 AUTH-403。
--   本迁移补目录点 act:personnel.employee.edit (挂 page:hr) + sys_role_menu 授权
--   (hr/admin) + sys_field_data 载体 points 追加 (hr/admin), 幂等只增;
--   与 server/db/seed/auth.sql §21 同值双写 (V255/V310 先例; 生产 Flyway-only 只跑本迁移)。
-- =====================================================================

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '维护员工信息', 2, 'act:personnel.employee.edit', 35 FROM sys_menu p
 WHERE p.perms = 'page:hr'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:personnel.employee.edit');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('hr', 'admin') AND r.deleted = FALSE
   AND m.perms = 'act:personnel.employee.edit'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:personnel.employee.edit"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key IN ('hr', 'admin')
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:personnel.employee.edit"]'::jsonb;