-- =====================================================================
-- V194__approval_flowdef_point.sql — 流程设计写点入权限目录
--
--   背景 (2026-11-02 用户指令「确保人力资源总监有创建自定义审批流的权限」):
--   审批中心「流程设计」页签的全部写口 (/approval/flowdef/save 整树保存 +
--   /approval/customtype/save|toggle|delete 自定义类型维护) 统一闸在
--   @RequiresPoint("approval.flowdef.edit") (policy: points=[approval.flowdef.edit]
--   bases=[admin], OR 语义)。该 can 点自 V165/V172 起只存在于注解与 policy,
--   权限目录 (sys_menu grp:/menu:/page:/act: 四前缀行) 从未有过对应载体行 →
--   role-points 校验 SYS-0105 拒收, 任何业务角色都授不了, 事实上只有 admin
--   基线能保存流程定义 (生产 总经办 同样不能)。
--   本段照 V191 手法补一行 act:approval.flowdef.edit 挂 审批中心 (menu:approval)
--   下, can 形 approval.flowdef.edit 与写闸点词形同构; admin 若依轨同步绑定;
--   业务角色零预授权 —— 人力资源总监的授予走 sysadmin role-points API
--   (载体权威 + sys_oper_log 授权面留痕), sync-config addPoints 同步登记防
--   矩阵重跑整替收走。
--   权限面: 无新端点无新点 (policy 不变, allPoints 仍 119); 目录 221→222 节点。
-- =====================================================================

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, '流程设计与自定义审批类型维护', 2, NULL, NULL, 'act:approval.flowdef.edit', NULL, 0, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'menu:approval'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:approval.flowdef.edit');

-- admin 若依 perms 轨同步绑定 (V189/V191 手法; 业务角色零预授权, 授予走 role-points API)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms = 'act:approval.flowdef.edit'
 ON CONFLICT (role_id, menu_id) DO NOTHING;
