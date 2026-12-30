-- =====================================================================
-- V256__payroll_nav_points.sql — 薪酬菜单重组刀 刀3 切片3「薪酬页签权限点建齐」
--   依据 docs/任务计划-薪酬菜单重组-2026-11-13.md §3.4 + 切片3 侦察结论:
--     * 5 个一级签 + 11 个二级签各一个 act 点, 纯前端显隐点 (无读键无写端点 →
--       permission-policy.json 零格, 不需重生成; 同 asset.board 先例 = 纯前端点只在
--       sys_menu + 前端 PT 表出现)。前端词表单源 web/src/permPoints.ts (16 键),
--       server 词面在 PayrollConstants (web.fast.perm-points 对账闸吃双引号字面量)。
--     * **初始不缩权**: 现在能进 /payroll 的角色 (载体含 menu:payroll 或 page:payroll:
--       finance / bdirector / gm / odirector / employee / hr) 全授 16 点; pa 经父角色
--       employee 载体继承, 也照旧可见全部签。admin 走 menus=["*"] 恒可见, 不进载体
--       (ADMIN_EXTRA_CAN 与 can 基线 122 不动)。
--     * 树位一律挂 page:payroll 下 (sys_menu 现无 act 挂 act 的先例: 0 行; 二级点挂
--       一级 act 会多出一层而权限页只按 parent_id 递归, 平铺更稳, 计划档口径「平铺列出」)。
--     * 双写纪律: seed db/seed/auth.sql §13 同批同值 (V255 先例, 免 id INSERT..SELECT
--       形态 —— 生产 Flyway-only 库的 sys_menu 序列已被 V157/V191/V194/V235/V255 的
--       免 id 插行推过 1233, 显式 id 会撞生产已有行, 故两侧都不带 id)。
--     * 幂等只增: NOT EXISTS / ON CONFLICT DO NOTHING / 载体 NOT @> 守卫, 重放同值零 DELETE。
--   测试库 (Flyway-only 不灌 auth.sql) 无角色载体行 → 授权两段 0 行 no-op (V235 同款语义),
--   目录行照插 (SysadminPermCatalog 从 sys_menu 现取, 写 SYS-0105 校验有键可认)。
-- =====================================================================

-- 取号前 setval 对齐 (母仓 V78~V81 曾显式 id 插共享表, 序列可能滞后 max(id); V235 先例)
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

-- ---------- 1. sys_menu 16 行 (menu_type=2 按钮行, 全挂薪酬页 page:payroll 下) ----------
-- 一级签 5 点
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：薪资配置', 2, 'act:payroll.nav.config', 200 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.config');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：计薪与发放', 2, 'act:payroll.nav.monthly', 201 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.monthly');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：电子工资条', 2, 'act:payroll.nav.slip', 202 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.slip');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：报表分析', 2, 'act:payroll.nav.report', 203 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.report');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：操作记录', 2, 'act:payroll.nav.oplog', 204 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.oplog');

-- 二级签 11 点 (薪资配置 5)
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：薪资项目', 2, 'act:payroll.nav.config.items', 205 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.config.items');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：计薪模板', 2, 'act:payroll.nav.config.templates', 206 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.config.templates');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：薪资组', 2, 'act:payroll.nav.config.groups', 207 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.config.groups');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：薪资档案', 2, 'act:payroll.nav.config.archives', 208 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.config.archives');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：薪酬设置', 2, 'act:payroll.nav.config.settings', 209 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.config.settings');

-- 二级签 (计薪与发放 3)
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：月度计薪单', 2, 'act:payroll.nav.monthly.monthly', 210 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.monthly.monthly');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：工资发放', 2, 'act:payroll.nav.monthly.pay', 211 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.monthly.pay');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：离职结算', 2, 'act:payroll.nav.monthly.settlements', 212 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.monthly.settlements');

-- 二级签 (电子工资条 3)
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：发放记录', 2, 'act:payroll.nav.slip.batches', 213 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.slip.batches');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：反馈记录', 2, 'act:payroll.nav.slip.feedbacks', 214 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.slip.feedbacks');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：发放统计', 2, 'act:payroll.nav.slip.stats', 215 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.slip.stats');

-- ---------- 2. sys_role_menu 若依 perms 轨 (粗粒度授权索引, 只增不删; 授「现在能看薪酬」六角色) ----------
-- employee/staff 双键兼容 (V4 建名 staff / seed 改名 employee, V235 同口径); pa 不在此列 ——
-- 其可见性来自父角色 employee 载体继承, 载体追加自动随继承生效。
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('finance', 'bdirector', 'gm', 'odirector', 'employee', 'staff', 'hr')
   AND r.deleted = FALSE
   AND m.perms IN ('act:payroll.nav.config', 'act:payroll.nav.monthly', 'act:payroll.nav.slip',
                   'act:payroll.nav.report', 'act:payroll.nav.oplog',
                   'act:payroll.nav.config.items', 'act:payroll.nav.config.templates',
                   'act:payroll.nav.config.groups', 'act:payroll.nav.config.archives',
                   'act:payroll.nav.config.settings',
                   'act:payroll.nav.monthly.monthly', 'act:payroll.nav.monthly.pay',
                   'act:payroll.nav.monthly.settlements',
                   'act:payroll.nav.slip.batches', 'act:payroll.nav.slip.feedbacks',
                   'act:payroll.nav.slip.stats')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 3. sys_field_data 载体 points 追加 (权威轨; act: 形才进 /me 的 can, 见 SysadminRoleQuery) ----------
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["act:payroll.nav.config", "act:payroll.nav.monthly", "act:payroll.nav.slip", "act:payroll.nav.report", "act:payroll.nav.oplog", "act:payroll.nav.config.items", "act:payroll.nav.config.templates", "act:payroll.nav.config.groups", "act:payroll.nav.config.archives", "act:payroll.nav.config.settings", "act:payroll.nav.monthly.monthly", "act:payroll.nav.monthly.pay", "act:payroll.nav.monthly.settlements", "act:payroll.nav.slip.batches", "act:payroll.nav.slip.feedbacks", "act:payroll.nav.slip.stats"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id IN (SELECT id FROM sys_role
                   WHERE role_key IN ('finance', 'bdirector', 'gm', 'odirector', 'employee', 'staff', 'hr')
                     AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["act:payroll.nav.config"]'::jsonb;
