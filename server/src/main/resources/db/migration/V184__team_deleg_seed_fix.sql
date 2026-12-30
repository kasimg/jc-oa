-- =====================================================================
-- V184__team_deleg_seed_fix.sql — 委托授权修刀 (腾讯测试环境 §14 自动冒烟 2026-10-30,
-- 计划 docs/任务计划-委托授权修刀-2026-10-30.md)。V161 demo 链四断点补齐, 四段全幂等,
-- seed 同值追加块见 db/seed/auth.sql §10 (V182→V183→V184 两度让号, 2026-10-30 并行链 face-baidu/supplier_legal_id_expiry 先占):
--   1) 补桥 (冒烟发现 A): V161 4c 的 SEED-P005.sys_user_id 桥在迁移期跑, 而 wangtingwei
--      账号是 seed 批次建的 —— 全新装库迁移先于 seed, 桥落空恒 NULL, 委托人圈人恒空集。
--      本段补存量库 (只填空: IS NULL 守卫照原段), 新装库由 seed §10 补;
--   2) hr 载体 + 工资三键 (发现 B 载体半边): employee 载体带 menu:payroll/page:payroll/
--      act:payslip.approve 而 hr 缺 → 「hr 点集 ⊇ employee」不变式从未成立, 可授角色恒
--      空集, 正例换绑恒 TEAM-0106。本段照 V161 4b 同手法补三键 (尾部整段追加);
--   3) hr 若依轨 + 资产/知识库/日报三菜单 (发现 B 若依半边): employee 自 V23/V24/V25
--      经 sys_role_menu 持 finance:asset/finance:kb/project:daily, hr 全缺, 同破 ⊇ 不变式;
--   4) 三总监若依轨收点 (发现 C): V161 ③ 只收了载体轨, seed 历史块授 bdirector/gm/
--      odirector 的 1220/1221 (act:role/act:user.manage) 仍在 —— 三角色实际点集越出
--      载体快照, T-1405 按现状必挂。按 perms 联删 (免 id 形态), admin 与 menu:sysadmin 零影响。
--   已手工修复的库 (2026-10-30 冒烟现场): 各段守卫全命中「已就位」= no-op, 与现场终态零漂移。
-- =====================================================================

-- ---------- 1. 补桥: SEED-P005 (吴主管) ← wangtingwei (只填空, 不夺已占桥) ----------
UPDATE hros_employee e
   SET sys_user_id = (SELECT id FROM sys_user WHERE username = 'wangtingwei' AND deleted = FALSE)
 WHERE e.emp_no = 'SEED-P005' AND e.deleted = FALSE AND e.sys_user_id IS NULL;

-- ---------- 2. hr 载体追加工资三键 (V161 4b 同手法: 尾部整段 || , NOT @> 幂等守卫) ----------
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["menu:payroll", "page:payroll", "act:payslip.approve"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'hr' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["act:payslip.approve"]'::jsonb;

-- ---------- 3. hr 若依 perms 轨补三行 (employee 自 V23/V24/V25 持有, perms 联查免 id 形态) ----------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'hr' AND r.deleted = FALSE
   AND m.perms IN ('finance:asset', 'finance:kb', 'project:daily')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 4. 三总监若依轨收点 (V161 ③ 的若依半边): 删 1220/1221 授权行 ----------
DELETE FROM sys_role_menu rm
 USING sys_role r, sys_menu m
 WHERE rm.role_id = r.id AND rm.menu_id = m.id
   AND r.role_key IN ('bdirector', 'gm', 'odirector') AND r.deleted = FALSE
   AND m.perms IN ('act:role', 'act:user.manage');
