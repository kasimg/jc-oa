-- =====================================================================
-- V421__retire_settle_month_and_permit_points.sql — 旧结算月报与付款许可权限点下线 (ticket 06)
--   下线 act:settle.permit (V78 付款许可残留) 与 act:settle.tab.projMonth /
--   act:settle.tab.payMonth (V310 数据域页签权限): 删目录行、角色授权行、载体 points 键。
--   幂等可重放; 目录键终态与 db/seed/auth.sql 同批同值。
-- =====================================================================

DELETE FROM sys_role_menu
 WHERE menu_id IN (SELECT id FROM sys_menu
                    WHERE perms IN ('act:settle.permit', 'act:settle.tab.projMonth', 'act:settle.tab.payMonth'));

DELETE FROM sys_menu WHERE perms IN ('act:settle.permit', 'act:settle.tab.projMonth', 'act:settle.tab.payMonth');

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         COALESCE((SELECT jsonb_agg(p ORDER BY ord) FROM jsonb_array_elements(data->'points')
                     WITH ORDINALITY AS t(p, ord)
                    WHERE p #>> '{}' NOT IN ('act:settle.permit', 'act:settle.tab.projMonth',
                                              'act:settle.tab.payMonth')), '[]'::jsonb))
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND (data->'points' @> '["act:settle.permit"]'::jsonb
        OR data->'points' @> '["act:settle.tab.projMonth"]'::jsonb
        OR data->'points' @> '["act:settle.tab.payMonth"]'::jsonb);
