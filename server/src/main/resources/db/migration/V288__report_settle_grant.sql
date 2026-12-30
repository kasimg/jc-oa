-- =====================================================================
-- V288__report_settle_grant.sql — 日报结算权限点 (admin + hr) + 旧「全员统计」权限清理
--   依据方案档 D18/D21/D24 与任务计划 V288 节:
--   * 四个 act 点挂 page:attend 下 (日报结算页 = 考勤页内新增签);
--   * 默认授 hr (现能操作考勤月报的角色) 与 admin;
--   * 旧全员统计页下线: 删除 act:report.manage 的菜单行/角色关联/载体点 (无残留)。
--   与 server/db/seed/auth.sql 同批双写 (V235/V255 先例): 种子只对 reset-dev 生效,
--   生产/测试库 Flyway-only, 故本迁移是唯一真源。
-- =====================================================================

-- ---------- 1. 四枚功能点 (挂 page:attend) ----------
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '日报结算查看', 2, 'report.settle.view', 192 FROM sys_menu p
 WHERE p.perms = 'page:attend'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'report.settle.view');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '日报结算重算', 2, 'report.settle.recalc', 193 FROM sys_menu p
 WHERE p.perms = 'page:attend'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'report.settle.recalc');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '日报结算确认', 2, 'report.settle.confirm', 194 FROM sys_menu p
 WHERE p.perms = 'page:attend'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'report.settle.confirm');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '日报结算微调', 2, 'report.settle.adjust', 195 FROM sys_menu p
 WHERE p.perms = 'page:attend'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'report.settle.adjust');

-- ---------- 2. sys_role_menu 若依 perms 轨 (hr + admin) ----------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('hr', 'admin') AND r.deleted = FALSE
   AND m.perms IN ('report.settle.view', 'report.settle.recalc',
                   'report.settle.confirm', 'report.settle.adjust')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 3. 载体点集 (权威轨; 幂等追加, 缺载体 = 0 行 no-op) ----------
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["report.settle.view", "report.settle.recalc", "report.settle.confirm", "report.settle.adjust"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'hr' AND deleted = FALSE)
   AND NOT data->'points' @> '["report.settle.view"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["report.settle.view", "report.settle.recalc", "report.settle.confirm", "report.settle.adjust"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'admin' AND deleted = FALSE)
   AND NOT data->'points' @> '["report.settle.view"]'::jsonb;

-- ---------- 4. 旧全员统计下线: act:report.manage 无残留 (D21) ----------
DELETE FROM sys_role_menu
 WHERE menu_id IN (SELECT id FROM sys_menu WHERE perms = 'act:report.manage');

DELETE FROM sys_menu WHERE perms IN ('act:report.manage');

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', (data->'points') - 'act:report.manage', TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND data->'points' @> '["act:report.manage"]'::jsonb;