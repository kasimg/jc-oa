-- =====================================================================
-- V294__payroll_nav_settings_point.sql — 薪资设置入口搬入薪资配置页刀 (方案 v1, D4/D7)
--   * 净零换点: 退役悬空点 act:payroll.nav.config.groups (薪资组签随合组刀已无消费),
--     新增 act:payroll.nav.config.settings (「薪资设置」二级签, 只授 finance;
--     admin 走 menus=["*"] 基线恒可见, 不进载体)。
--   * payroll.group.edit 菜单显示名改「薪资设置」(点键与保存闸不变; 入口搬到薪酬配置页)。
--   * 新库 (按序重放) / 老库 (增量执行) 终态一致: 目录行 / sys_role_menu 授权行 /
--     角色载体 points 三轨同批换点。
--   * 幂等: NOT EXISTS / ON CONFLICT DO NOTHING / 载体 NOT @> 守卫, 重放同值零副作用。
--   测试库 (Flyway-only, 不灌 auth.sql) 无角色载体行 → 授权两段 0 行 no-op (V256/V272 同款语义),
--   目录行照插 (SysadminPermCatalog 从 sys_menu 现取)。
-- =====================================================================

-- 取号前 setval 对齐 (母仓 V78~V81 曾显式 id 插共享表, 序列可能滞后 max(id); V256 先例)
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

-- ---------- 1. 退役 groups 悬空点 (授权行 → 目录行 → 载体 points 保序摘元素, V291 同款) ----------
DELETE FROM sys_role_menu
 WHERE menu_id IN (SELECT id FROM sys_menu WHERE perms = 'act:payroll.nav.config.groups');

DELETE FROM sys_menu WHERE perms IN ('act:payroll.nav.config.groups');

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         COALESCE((SELECT jsonb_agg(p ORDER BY ord) FROM jsonb_array_elements(data->'points')
                     WITH ORDINALITY AS t(p, ord)
                    WHERE p #>> '{}' <> 'act:payroll.nav.config.groups'), '[]'::jsonb))
 WHERE biz_object = 'sysadmin.role'
   AND data->'points' IS NOT NULL
   AND jsonb_typeof(data->'points') = 'array'
   AND data->'points' ? 'act:payroll.nav.config.groups';

-- ---------- 2. 新增 settings 点目录行 (207 = groups 原槽位, 计薪模板 206 与薪资档案 208 之间) ----------
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：薪资设置', 2, 'act:payroll.nav.config.settings', 207 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.config.settings');

-- ---------- 3. sys_role_menu 授权行: 只授 finance (admin 走 menus=["*"] 不进此轨) ----------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'finance' AND r.deleted = FALSE
   AND m.perms = 'act:payroll.nav.config.settings'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 4. sys_field_data 载体 points 追加: 只给 finance (权威轨; act: 形才进 /me 的 can) ----------
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["act:payroll.nav.config.settings"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'finance' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["act:payroll.nav.config.settings"]'::jsonb;

-- ---------- 5. payroll.group.edit 菜单显示名改「薪资设置」(点键/保存闸不变) ----------
UPDATE sys_menu SET name = '薪资设置' WHERE perms = 'payroll.group.edit';