-- =====================================================================
-- V310__data_scope_tab_points.sql — 数据域页签权限点 (任务计划 2026-12-17 §3.3)
--   依据文档 docs/任务计划-数据域页签权限-2026-12-17.md §3.3:
--     * 11 个 act 点: 5 个项目页签点挂 page:projects, 6 个结算点挂 page:settle;
--     * 默认授予按 §3.3 表逐条落 (不少不多), 载体 points (权威轨) + sys_role_menu
--       (若依 perms 粗粒度索引) 双轨同批;
--     * 纯前端显隐/读口服务内判点 (无写端点 → permission-policy 零格);
--     * 幂等只增: NOT EXISTS / ON CONFLICT DO NOTHING / 载体 NOT @> 守卫, 重放零副作用;
--       admin 显式进两轨 (同 V288; PointGate 超管恒通是另一层, 权限页可勾选态以载体为准);
--       pa 角色仅 seed 建 (Flyway-only 测试库无此行 = 授权/载体段 0 行 no-op, V256 同款)。
--   与 server/db/seed/auth.sql 末尾追加块同批同值 (V288 先例): 生产 Flyway-only 只跑本迁移,
--   种子 §4 载体行是整替快照, 故 seed 侧追加块排在 §4 之后重放一遍, 新库/老库终态一致。
-- =====================================================================

-- 取号前 setval 对齐 (母仓 V78~V81 曾显式 id 插共享表, 序列可能滞后 max(id); V256 先例)
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

-- ---------- 1. 项目页签 5 点 (挂 page:projects) ----------
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '项目页签：我负责的（项目负责人）', 2, 'act:project.tab.pm', 210 FROM sys_menu p
 WHERE p.perms = 'page:projects' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:project.tab.pm');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '项目页签：我负责的（商务负责人）', 2, 'act:project.tab.biz', 211 FROM sys_menu p
 WHERE p.perms = 'page:projects' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:project.tab.biz');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '项目页签：我参与的（项目成员）', 2, 'act:project.tab.member', 212 FROM sys_menu p
 WHERE p.perms = 'page:projects' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:project.tab.member');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '项目页签：我参与的（项目助理）', 2, 'act:project.tab.assistant', 213 FROM sys_menu p
 WHERE p.perms = 'page:projects' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:project.tab.assistant');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '项目页签：全部', 2, 'act:project.tab.all', 214 FROM sys_menu p
 WHERE p.perms = 'page:projects' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:project.tab.all');

-- ---------- 2. 结算页签 5 点 + 结算记录全部 1 点 (挂 page:settle) ----------
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '结算页签：结算记录', 2, 'act:settle.tab.record', 220 FROM sys_menu p
 WHERE p.perms = 'page:settle' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:settle.tab.record');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '结算页签：结算单', 2, 'act:settle.tab.bill', 221 FROM sys_menu p
 WHERE p.perms = 'page:settle' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:settle.tab.bill');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '结算页签：项目结算月报', 2, 'act:settle.tab.projMonth', 222 FROM sys_menu p
 WHERE p.perms = 'page:settle' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:settle.tab.projMonth');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '结算页签：结算打款月报', 2, 'act:settle.tab.payMonth', 223 FROM sys_menu p
 WHERE p.perms = 'page:settle' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:settle.tab.payMonth');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '结算页签：催促记录', 2, 'act:settle.tab.urge', 224 FROM sys_menu p
 WHERE p.perms = 'page:settle' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:settle.tab.urge');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '结算记录：全部', 2, 'act:settle.record.all', 225 FROM sys_menu p
 WHERE p.perms = 'page:settle' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:settle.record.all');

-- ---------- 3. sys_role_menu 若依 perms 轨 (默认授予按 §3.3 表逐条) ----------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r
  JOIN (VALUES
      ('admin', 'act:project.tab.pm'), ('pm', 'act:project.tab.pm'),
      ('admin', 'act:project.tab.biz'), ('business', 'act:project.tab.biz'),
      ('admin', 'act:project.tab.member'),
      ('admin', 'act:project.tab.assistant'), ('pa', 'act:project.tab.assistant'),
      ('admin', 'act:project.tab.all'), ('pdirector', 'act:project.tab.all'),
      ('bdirector', 'act:project.tab.all'), ('gm', 'act:project.tab.all'),
      ('odirector', 'act:project.tab.all'), ('finance', 'act:project.tab.all'),
      ('admin', 'act:settle.tab.record'), ('pm', 'act:settle.tab.record'),
      ('business', 'act:settle.tab.record'), ('finance', 'act:settle.tab.record'),
      ('pdirector', 'act:settle.tab.record'), ('bdirector', 'act:settle.tab.record'),
      ('gm', 'act:settle.tab.record'), ('odirector', 'act:settle.tab.record'),
      ('admin', 'act:settle.tab.bill'), ('business', 'act:settle.tab.bill'),
      ('finance', 'act:settle.tab.bill'), ('pdirector', 'act:settle.tab.bill'),
      ('bdirector', 'act:settle.tab.bill'), ('gm', 'act:settle.tab.bill'),
      ('odirector', 'act:settle.tab.bill'),
      ('admin', 'act:settle.tab.projMonth'), ('business', 'act:settle.tab.projMonth'),
      ('finance', 'act:settle.tab.projMonth'), ('pdirector', 'act:settle.tab.projMonth'),
      ('bdirector', 'act:settle.tab.projMonth'), ('gm', 'act:settle.tab.projMonth'),
      ('odirector', 'act:settle.tab.projMonth'),
      ('admin', 'act:settle.tab.payMonth'), ('business', 'act:settle.tab.payMonth'),
      ('finance', 'act:settle.tab.payMonth'), ('pdirector', 'act:settle.tab.payMonth'),
      ('bdirector', 'act:settle.tab.payMonth'), ('gm', 'act:settle.tab.payMonth'),
      ('odirector', 'act:settle.tab.payMonth'),
      ('admin', 'act:settle.tab.urge'), ('business', 'act:settle.tab.urge'),
      ('finance', 'act:settle.tab.urge'), ('pdirector', 'act:settle.tab.urge'),
      ('bdirector', 'act:settle.tab.urge'), ('gm', 'act:settle.tab.urge'),
      ('odirector', 'act:settle.tab.urge'),
      ('admin', 'act:settle.record.all'), ('business', 'act:settle.record.all'),
      ('finance', 'act:settle.record.all'), ('pdirector', 'act:settle.record.all'),
      ('bdirector', 'act:settle.record.all'), ('gm', 'act:settle.record.all'),
      ('odirector', 'act:settle.record.all')
  ) AS g(role_key, perms) ON r.role_key = g.role_key AND r.deleted = FALSE
  JOIN sys_menu m ON m.perms = g.perms
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 4. sys_field_data 载体 points 追加 (权威轨; act: 形才进 /me 的 can) ----------
UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || v.points, TRUE)
  FROM sys_role r,
       (VALUES
           ('admin', '["act:project.tab.pm", "act:project.tab.biz", "act:project.tab.member", "act:project.tab.assistant", "act:project.tab.all", "act:settle.tab.record", "act:settle.tab.bill", "act:settle.tab.projMonth", "act:settle.tab.payMonth", "act:settle.tab.urge", "act:settle.record.all"]'::jsonb),
           ('business', '["act:project.tab.biz", "act:settle.tab.record", "act:settle.tab.bill", "act:settle.tab.projMonth", "act:settle.tab.payMonth", "act:settle.tab.urge", "act:settle.record.all"]'::jsonb),
           ('pm', '["act:project.tab.pm", "act:settle.tab.record"]'::jsonb),
           ('finance', '["act:project.tab.all", "act:settle.tab.record", "act:settle.tab.bill", "act:settle.tab.projMonth", "act:settle.tab.payMonth", "act:settle.tab.urge", "act:settle.record.all"]'::jsonb),
           ('pdirector', '["act:project.tab.all", "act:settle.tab.record", "act:settle.tab.bill", "act:settle.tab.projMonth", "act:settle.tab.payMonth", "act:settle.tab.urge", "act:settle.record.all"]'::jsonb),
           ('bdirector', '["act:project.tab.all", "act:settle.tab.record", "act:settle.tab.bill", "act:settle.tab.projMonth", "act:settle.tab.payMonth", "act:settle.tab.urge", "act:settle.record.all"]'::jsonb),
           ('gm', '["act:project.tab.all", "act:settle.tab.record", "act:settle.tab.bill", "act:settle.tab.projMonth", "act:settle.tab.payMonth", "act:settle.tab.urge", "act:settle.record.all"]'::jsonb),
           ('odirector', '["act:project.tab.all", "act:settle.tab.record", "act:settle.tab.bill", "act:settle.tab.projMonth", "act:settle.tab.payMonth", "act:settle.tab.urge", "act:settle.record.all"]'::jsonb),
           ('pa', '["act:project.tab.assistant"]'::jsonb)
       ) AS v(role_key, points)
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key = v.role_key
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> v.points;
