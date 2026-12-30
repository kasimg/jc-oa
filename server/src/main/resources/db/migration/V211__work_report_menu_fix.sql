-- V211__work_report_menu_fix.sql — V203 工作汇报菜单树缺陷修复 (2026-11-03 抽屉化拷问刀集成测试揪出)
--
-- 缺陷链: V203 页节点 perms 误写 'page:report' (应为 page:workreport) → 同迁移内 act 节点的
-- 父查找 (perms = 'page:workreport') 永远落空 → sys_menu 从未出现 act:report.manage 行 →
-- 权限页发点 (SysadminRoleService.grantIndex 按 sys_menu.perms 匹配) 挂不上授权索引 →
-- PointGate 的 act: 词面腿 (sys_role_menu → sys_menu.perms) 永不命中 —— 非 admin 角色发了点
-- 看全员统计仍 REPORT-1008 (admin 靠基线恒真遮住了这条断链, 冒烟没红)。全库 'page:report'
-- 词面唯一来源即 V203 误插行, 他域无此词, 收窄到 menu:workreport 之子更稳。
-- 三步幂等 (已迁移库重放安全): ① 页节点改词 ② 补插 act 节点 ③ admin 授权索引补齐。

-- ① 页节点改 perms: page:report → page:workreport
UPDATE sys_menu
   SET perms = 'page:workreport'
 WHERE perms = 'page:report'
   AND parent_id = (SELECT id FROM sys_menu WHERE perms = 'menu:workreport')
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:workreport');

-- ② 补插「查看全员统计」按钮节点 (父 = 页节点; 照 V203 原形)
INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, '查看全员统计', 2, NULL, NULL, 'act:report.manage', NULL, 0, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:workreport'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:report.manage');

-- ③ admin 授权索引补齐 (menu:workreport V203 已挂; 幂等)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:workreport', 'page:workreport', 'act:report.manage')
 ON CONFLICT (role_id, menu_id) DO NOTHING;
