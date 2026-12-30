-- =====================================================================
-- V161__team_deleg_grant.sql — 委托授权刀 (计划 §1.1/§1.4, 2026-10-27):
--   部门负责人在本部门子树内给员工换角色的服务端基座。四段全幂等 (零 DELETE,
--   重放同值; jsonb 数组操作带 NOT @> / NOT IN 守卫), seed 双写见 db/seed/auth.sql §3b/§4b。
--   1) 新树点 menu:team / page:team / act:team.assign (镜像 sysadmin 族 1218/1219/1221
--      形态, 挂 grp:G3 组织与配置 id=1207 下; 免 id 插入照 V106/V157 先例, 取号前 setval 对齐
--      —— 母仓 V78~V81 曾显式 id 插共享表, 序列可能滞后 max(id));
--   2) sys_role_menu 追加轨授 admin (只增不删, ON CONFLICT DO NOTHING 照 V72/V77 先例);
--   3) bdirector/gm/odirector 三载体收点: points 删 act:role / act:user.manage
--      (随刀修债 Q12=①, jsonb 数组过滤幂等; admin 载体零影响, menu:sysadmin/page:sysadmin 保留);
--   4) demo 夹具: employee 载体 delegatable:true (可被委托分发的低危角色, 契约钦定);
--      hr 载体与若依 perms 双轨追加三 team 点 (demo 委托人 = wangtingwei —— hr 点集 ⊇
--      employee 点集, 正例「换成 employee」才通, 理由见 4b 段注);
--      SEED-TECH.leader_emp_id → 吴主管 (SEED-P005 新造演示员工, 账号桥 wangtingwei)
--      —— 圈人判据「持点 ∧ 是 leader」的演示链。
--   测试库 (Flyway-only, 不灌 auth.sql) 内 seed 载体行缺省 → 4) 各 UPDATE 命中 0 行 no-op,
--   demo 链由集成测试自造数; 迁移幂等语义不受影响。
-- =====================================================================

-- ---------- 1. 新树点 (免 id, 镜像 sysadmin 族形态) ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT 1207, '团队管理', 1, 'team', 'team/index', 'menu:team', 'users', 40, 0, 0
 WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:team');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '团队管理页', 1, NULL, NULL, 'page:team', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:team'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:team');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, '调整团队成员角色', 2, NULL, NULL, 'act:team.assign', NULL, 0, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:team'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:team.assign');

-- ---------- 2. sys_role_menu 追加轨授 admin (供 @perm.has / 若依 perms 轨) ----------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT 1, m.id FROM sys_menu m
 WHERE m.perms IN ('menu:team', 'page:team', 'act:team.assign')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 3. 三总监载体收点 (Q12=①): points 删 act:role / act:user.manage ----------
-- 过滤式重写幂等: 两键已不在时聚合结果 = 原数组, 重放写回同值 (保序走 WITH ORDINALITY)
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         COALESCE((SELECT jsonb_agg(p ORDER BY ord) FROM jsonb_array_elements(data->'points')
                     WITH ORDINALITY AS t(p, ord)
                    WHERE p #>> '{}' NOT IN ('act:role', 'act:user.manage')), '[]'::jsonb))
 WHERE biz_object = 'sysadmin.role'
   AND biz_id IN (SELECT id FROM sys_role
                   WHERE role_key IN ('bdirector', 'gm', 'odirector') AND deleted = FALSE);

-- ---------- 4a. employee 载体 delegatable:true (可委托标记, demo) ----------
UPDATE sys_field_data
   SET data = jsonb_set(data, '{delegatable}', 'true'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'employee' AND deleted = FALSE)
   AND NOT data @> '{"delegatable": true}';

-- ---------- 4b. hr 载体追加三 team 点 (demo 委托人, 树点轨幂等追加) ----------
-- 委托人选 hr 的理由: 委托人有效点集须 ⊇ 被授角色点集 (§0-3) —— hr 载体 (90+ 键) ⊇
-- employee 载体 (34 键), 正例「换成 employee」才走得通; approval_staff (V157, 12 键) ⊉
-- employee 会恒报 TEAM-0106。持点是圈人判据之一, 另一半 leader 判据见 4c —— hr 持有者
-- 只有被设为 leader 才圈中, 菜单多出的「团队管理」入口对非 leader 恒空列表 (§1.2 契约)。
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["menu:team", "page:team", "act:team.assign"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'hr' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["act:team.assign"]'::jsonb;

-- hr 若依 perms 轨同步三行 (粗粒度授权索引, 照 V157 approval_staff 先例; 载体为准)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'hr' AND r.deleted = FALSE
   AND m.perms IN ('menu:team', 'page:team', 'act:team.assign')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 4c. demo: SEED-TECH 负责人 → 吴主管 (账号 wangtingwei, hr) ----------
-- 圈人链: wangtingwei (hr, 持 act:team.assign) ←桥— 吴主管 (SEED-P005, TECH 正式) ←leader— SEED-TECH;
-- 冒烟正例 = wangtingwei 把李四 (seed_apr02, approval_staff) 换到 employee (delegatable:true,
-- 点集 ⊆ hr)。员工照 V103 假名手法新造, 桥/leader 两步幂等 (is null / is distinct from 守卫)。
INSERT INTO hros_employee
    (emp_no, emp_name, sex, mobile, email, department_id, position_id,
     work_status, hire_date, probation_months, formal_dt, remark)
SELECT 'SEED-P005', '吴主管', 1, '19900000005', 'wuzhuguan.example@example.test',
       (SELECT id FROM hros_department WHERE serial_no = 'SEED-TECH' AND deleted = FALSE),
       (SELECT id FROM hros_position WHERE job_title_number = 'SEED-JOB-01' AND deleted = FALSE),
       2, DATE '2025-06-01', 3, DATE '2025-09-01',
       '演示: 技术部负责人 (团队管理 demo, 登录账号 wangtingwei, 演示口令 DevSmoke123)'
  WHERE NOT EXISTS (SELECT 1 FROM hros_employee WHERE emp_no = 'SEED-P005' AND deleted = FALSE);

UPDATE hros_employee
   SET sys_user_id = (SELECT id FROM sys_user WHERE username = 'wangtingwei' AND deleted = FALSE)
 WHERE emp_no = 'SEED-P005' AND deleted = FALSE AND sys_user_id IS NULL;

UPDATE hros_department
   SET leader_emp_id = (SELECT id FROM hros_employee WHERE emp_no = 'SEED-P005' AND deleted = FALSE),
       leader_name   = '吴主管'
 WHERE serial_no = 'SEED-TECH' AND deleted = FALSE
   AND leader_emp_id IS DISTINCT FROM
       (SELECT id FROM hros_employee WHERE emp_no = 'SEED-P005' AND deleted = FALSE);
