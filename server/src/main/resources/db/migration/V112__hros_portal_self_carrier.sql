-- =====================================================================
-- V112__hros_portal_self_carrier.sql — 员工自助门户权限播种 (双轨, V106+V107 合一样板)
--   portal/ (5214 员工自助门户) 第一刀: approval_staff 三角色用户需
--   ① 门户两页菜单键 menu:my-attendance / menu:my-requests —— /sysadmin/me 的
--      role.menus 单源是 sys_field_data 载体行 (V107 教训: 只挂 sys_role_menu 轨
--      前端守卫拿不到 menus), 门户路由守卫据此放行;
--   ② 自助打卡功能点 attendance.punch.self —— 写闸有效点集 = 载体树点 ∪ 若依 perms
--      (sys_role_menu 轨, V106 先例: 无前缀纯功能点走这轨才进 PointGate 判集),
--      与管理面代打卡点 attendance.punch.edit 互不包含, 员工角色不连带替他人打卡能力。
--   两轨一并播种: 载体行整行重写 (原三点原样保留) + sys_menu 行 + sys_role_menu 链。
-- =====================================================================

-- 1) sysadmin.role 载体行 (menu: 前缀键去前缀后进 role.menus; 纯功能点位不参与该分类, 保留为语义留痕)
UPDATE sys_field_data SET data =
  '{"base":"employee","points":["menu:approval","approval.form.apply","approval.form.review","attendance.punch.self","menu:my-attendance","menu:my-requests"]}'::jsonb
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'approval_staff');

-- 2) 门户页面与自助打卡点进 sys_menu 树 (照 V106 结构先例: 页面行 + 按钮行;
--    门户页组件不住 web 路由, component 仅元数据留痕)
-- 并入母仓链同步: 母仓 V78~V81 曾显式 id 插共享表, 序列可能滞后 max(id), 取号前先对齐
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, order_num, visible, status)
VALUES (0, '我的考勤', 1, '/my-attendance', 'hros/portal/self-attendance', 'menu:my-attendance', 16, 0, 0);

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, order_num, visible, status)
VALUES (0, '我的申请', 1, '/my-requests', 'hros/portal/my-requests', 'menu:my-requests', 17, 0, 0);

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT m.id, '自助打卡', 2, 'attendance.punch.self', 10 FROM sys_menu m WHERE m.perms = 'menu:my-attendance';

-- 3) 挂 approval_staff 角色 (若依 perms 轨, 与载体行并轨消费口径见 PointGate 注释)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'approval_staff'
   AND m.perms IN ('menu:my-attendance', 'menu:my-requests', 'attendance.punch.self');
