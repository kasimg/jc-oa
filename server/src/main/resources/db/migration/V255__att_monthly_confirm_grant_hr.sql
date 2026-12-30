-- =====================================================================
-- V255__att_monthly_confirm_grant_hr.sql — 考勤月报增强刀 A 「确认下发」权限点挂 hr
--   依据 docs/任务计划-考勤月报增强-2026-11-13.md §二「维持现状 Q3」(管理端代确认/取消 UI 不补,
--   只补种子: attendance.monthly.confirm 挂 hr, 「确认下发」按钮出现)。
--
--   本点历史上只在 permission-policy 走 admin 基线 (V117 注释「无需播种」), hr 角色无挂载 →
--   页面按钮不出现。与 server/db/seed/auth.sql 同批双写 (V235 先例): 种子只对 reset-dev 生效,
--   生产/测试库 Flyway-only, 故本迁移是唯一真源。
-- =====================================================================

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '考勤月报确认下发', 2, 'attendance.monthly.confirm', 190 FROM sys_menu p
 WHERE p.perms = 'page:attend'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'attendance.monthly.confirm');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'hr' AND r.deleted = FALSE
   AND m.perms = 'attendance.monthly.confirm'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["attendance.monthly.confirm"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'hr' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["attendance.monthly.confirm"]'::jsonb;
