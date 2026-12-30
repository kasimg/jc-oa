-- =====================================================================
-- V341__payroll_confidential_menu_reparent.sql — 保密区薪酬管理菜单改挂人事目录组
--
--   需求 (2026-12-23): 保密区薪酬管理菜单整体自「财务」组挪到「人力资源管理中心」组末尾。
--   前端侧栏分组在 web/src/menus.ts 静态单源; 本迁移同步后端权限目录树:
--   sys_menu 无「人力资源管理中心」节点, 现有人事目录组 = grp:G4 (组名保持「人事」不动),
--   将 menu:payroll-confidential 改挂其下并排组末 (order_num=150; 既有组内最大 140)。
--   仅改父节点与组内序, 名称/路径/权限键/page+act 子树/默认授权全部不动;
--   幂等可重放; 与 server/db/seed/auth.sql §20/§24 同值双写。
-- =====================================================================

UPDATE sys_menu m
   SET parent_id = g.id,
       order_num = 150
  FROM sys_menu g
 WHERE m.perms = 'menu:payroll-confidential'
   AND g.perms = 'grp:G4';