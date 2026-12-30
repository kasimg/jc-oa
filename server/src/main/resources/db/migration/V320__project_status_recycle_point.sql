-- =====================================================================
-- V320__project_status_recycle_point.sql — 项目状态逆流转权限点 (任务计划 2026-12-18)
--   依据 docs/任务计划-项目状态逆流转-2026-12-18.md §3.3:
--     * 1 个 act 点: act:status.recycle「状态：已收款 → 执行中」挂 page:project;
--     * 默认授予: admin / business / bdirector (商务、商务总监、管理员);
--     * sys_role_menu + 载体 points 双轨同批; 幂等只增 (与 V310 同形态:
--       NOT EXISTS / ON CONFLICT DO NOTHING / 载体 NOT @> 守卫, 重放零副作用);
--     * 与 server/db/seed/auth.sql §16 同值 (Flyway-only 生产只跑迁移, 种子重放终态一致)。
-- =====================================================================

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '状态：已收款 → 执行中', 2, 'act:status.recycle', 0 FROM sys_menu p
 WHERE p.perms = 'page:project' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:status.recycle');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r
  JOIN (VALUES
      ('admin', 'act:status.recycle'), ('business', 'act:status.recycle'), ('bdirector', 'act:status.recycle')
  ) AS g(role_key, perms) ON r.role_key = g.role_key AND r.deleted = FALSE
  JOIN sys_menu m ON m.perms = g.perms
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:status.recycle"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key IN ('admin', 'business', 'bdirector')
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:status.recycle"]'::jsonb;