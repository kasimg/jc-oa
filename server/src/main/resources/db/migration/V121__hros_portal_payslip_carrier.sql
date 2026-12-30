-- =====================================================================
-- V121__hros_portal_payslip_carrier.sql — 门户「我的工资条」菜单 carrier 扩点 (薪酬收尾刀, 只看型)
--   portal/ (5214) 第三个自助页: approval_staff 三角色用户需
--   menu:my-payslip —— /sysadmin/me 的 role.menus 单源是 sys_field_data 载体行
--   (V112 教训: 只挂 sys_role_menu 轨前端守卫拿不到 menus), 门户路由守卫据此放行。
--   本刀纯读无新写点: GET /api/payroll/self/monthly 走 ReadGate 轨
--   (readAcl=["*"], 登录即可读 + 服务端身份闸会话反查本人), 不新增功能点;
--   admin 载体 ["*"] 全通行不动。载体行整行重写 (V117 后七点原样保留 + 本键)。
-- =====================================================================

-- 1) sysadmin.role 载体行扩点 (menu: 前缀键去前缀后进 role.menus, 门户守卫消费)
UPDATE sys_field_data SET data =
  '{"base":"employee","points":["menu:approval","approval.form.apply","approval.form.review","attendance.punch.self","menu:my-attendance","menu:my-requests","attendance.confirm.self","menu:my-payslip"]}'::jsonb
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'approval_staff');

-- 2) 门户页进 sys_menu 树 (照 V112 结构先例; 组件不住 web 路由, component 仅元数据留痕)
-- 并入母仓链同步: 母仓 V78~V81 曾显式 id 插共享表, 序列可能滞后 max(id), 取号前先对齐
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, order_num, visible, status)
VALUES (0, '我的工资条', 1, '/my-payslip', 'hros/portal/my-payslip', 'menu:my-payslip', 18, 0, 0);

-- 3) 挂 approval_staff 角色 (若依 perms 轨, 与载体行并轨消费口径见 PointGate 注释)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'approval_staff'
   AND m.perms = 'menu:my-payslip';
