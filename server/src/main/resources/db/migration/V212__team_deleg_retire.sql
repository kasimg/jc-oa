-- =====================================================================
-- V212__team_deleg_retire.sql — 团队管理退役 (2026-11-04, 任务计划
-- docs/任务计划-功能优化菜单与资产-2026-11-04.md 决策 #2): 委托授权职能
-- 已由「系统账号(角色必选)+数据域档位」与角色维护页全覆盖, 前后端全删 ——
-- web 页面/数据层 + /api/team/* 三端点 + com.jc.oa.system.team 包本刀同撤。
--   1) V161 树点三行退役 (menu:team / page:team / act:team.assign) + sys_role_menu
--      授权行 (admin/hr 两批) 按 perms 联删 (免 id 形态, 幂等);
--   2) hr 载体 points 收三 team 键 (V161 4b 追加的回收, 过滤式重写幂等);
--   3) employee 载体 delegatable 键摘除 (委托授权刀产物, 前后端消费方全无,
--      data - 'delegatable' 对缺键载体 no-op);
--   4) demo 夹具保留不动: SEED-P005 (吴主管) 员工行与 SEED-TECH leader 桥是
--      合法演示数据, 与委托授权无耦合, 不随本刀清理。
-- V161/V184 已发布迁移不改 (只增纪律); 测试库 (Flyway-only) 各段命中 0 行 no-op。
-- =====================================================================

-- ---------- 1. 树点三行 + 若依授权行退役 ----------
DELETE FROM sys_role_menu
 WHERE menu_id IN (SELECT id FROM sys_menu WHERE perms IN ('menu:team', 'page:team', 'act:team.assign'));

DELETE FROM sys_menu WHERE perms IN ('menu:team', 'page:team', 'act:team.assign');

-- ---------- 2. hr 载体 points 收三 team 键 (过滤式重写, 保序幂等) ----------
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         COALESCE((SELECT jsonb_agg(p ORDER BY ord) FROM jsonb_array_elements(data->'points')
                     WITH ORDINALITY AS t(p, ord)
                    WHERE p #>> '{}' NOT IN ('menu:team', 'page:team', 'act:team.assign')), '[]'::jsonb))
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'hr' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND data->'points' @> '["act:team.assign"]'::jsonb;

-- ---------- 3. employee 载体 delegatable 键摘除 (缺键 no-op) ----------
UPDATE sys_field_data
   SET data = data - 'delegatable'
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'employee' AND deleted = FALSE)
   AND data ? 'delegatable';
