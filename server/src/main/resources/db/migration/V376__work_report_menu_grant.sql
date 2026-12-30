-- =====================================================================
-- V376__work_report_menu_grant.sql — 工作汇报升个人中心一级菜单: 非供应商角色补授菜单/页面点
--   V203 曾在迁移期给既有载体追加 menu:workreport/page:workreport, 但 seed §4 的载体快照是
--   ON CONFLICT DO UPDATE 整替, 且新库先迁移后 seed 会让预置角色丢失这两点 → 升为顶层菜单后
--   只有 admin('*') 看得到「工作汇报」。本迁移对所有非供应商载体幂等补齐两点 (填报对全体
--   在职账号开放, 不设权限点); supplier 不授 (Gate 读键 denyBases 同时拦)。
-- =====================================================================

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         f.data->'points' || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text('["menu:workreport", "page:workreport"]'::jsonb) AS v(k)
              WHERE NOT f.data->'points' @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
 WHERE f.biz_object = 'sysadmin.role'
   AND jsonb_typeof(f.data->'points') = 'array'
   AND COALESCE(f.data->>'base', '') <> 'supplier';