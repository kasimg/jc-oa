-- =====================================================================
-- V355__biz_timeline_menu.sql — 统一业务时间线菜单权限 (ticket 02)
--   菜单两行挂财务 grp:G2: menu:timeline (path=timeline, 业务时间线) + page:timeline (隐藏页面行);
--   复用读键 bizTimeline 的 readAcl 权限 (readRoles=["*"], scope=mine 项目并集裁行),
--   不新增 act 功能点 (页面只读, 无权写动作)。
--   授予: admin 两行显式授 (sys_role_menu 留痕轨); 内部角色 2/3/5-12 默认勾 menu:timeline;
--   载体 sys_field_data(非供应商角色) 幂等追加 menu:timeline —— 生产 Flyway-only 不灌 seed, 迁移自带。
--   与 server/db/seed/auth.sql 尾部 §26 同值 (V48 双写纪律)。
-- =====================================================================

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '业务时间线', 1, 'timeline', 'timeline/index', 'menu:timeline', 'history', 65, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G2'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:timeline');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '业务时间线页（多维筛选与变更详情）', 1, NULL, NULL, 'page:timeline', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:timeline'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:timeline');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:timeline', 'page:timeline')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.id IN (2, 3, 5, 6, 7, 8, 9, 10, 11, 12) AND r.deleted = FALSE
   AND m.perms = 'menu:timeline'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["menu:timeline"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:timeline"]'::jsonb;
