-- =====================================================================
-- V107__hros_approval_role_carrier.sql — 审批协作角色权限载体补行
--   V106 挂了 sys_role_menu (若依 perms 轨, @RequiresPoint 写闸生效) 但漏了
--   sysadmin.role 权限载体 (sys_field_data 行, /sysadmin/me 的 role.menus 与树点单源):
--   后果 = 演示用户登录成功、写点闸能过, 但前端 menus 为空、路由守卫进不了 /approval。
--   两轨并轨消费口径见 PointGate/SysadminRoleQuery 注释, 载体行由 role-points 保存路径
--   维护 (seed 侧手写一行, 照 V33/V48 载体操作先例)。
-- =====================================================================

INSERT INTO sys_field_data (biz_object, biz_id, data)
SELECT 'sysadmin.role', r.id,
       '{"base":"employee","points":["menu:approval","approval.form.apply","approval.form.review"]}'::jsonb
  FROM sys_role r
 WHERE r.role_key = 'approval_staff';
