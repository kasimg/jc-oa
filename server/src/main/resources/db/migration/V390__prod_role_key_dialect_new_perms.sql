-- =====================================================================
-- V390__prod_role_key_dialect_new_perms.sql — 生产旧 role_key 方言补齐新权限/菜单点
--   生产历史库保留 V4 旧键 business-director/project-director/staff (sys_field_data 载体
--   base 已规范为 bdirector/pdirector/employee), 槽1 用规范键; 348..389 新迁移的授权列表
--   只写规范键, 且部分按槽1角色 id 列表 (生产 id 已重排) 致漏授。
--   本迁移按旧键补授同等新点; 槽1 无旧键 → 0 行, 幂等。
-- =====================================================================

-- ---------- 1. 旧键补授与规范键同等的新菜单/页面/动作点 ----------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('business-director', 'project-director')
   AND r.deleted = FALSE
   AND m.perms IN (
     'menu:inquiry', 'page:inquiry', 'act:inquiry.edit',
     'menu:pricingHistory', 'page:pricingHistory', 'act:pricingHistory.export',
     'act:projectForecast.edit', 'act:operating.export', 'act:reconcile.export'
   )
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         f.data->'points' || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text(
                 '["menu:inquiry", "page:inquiry", "act:inquiry.edit",
                   "menu:pricingHistory", "page:pricingHistory", "act:pricingHistory.export",
                   "act:projectForecast.edit", "act:operating.export", "act:reconcile.export"]'::jsonb
               ) AS v(k)
              WHERE NOT f.data->'points' @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('business-director', 'project-director')
   AND jsonb_typeof(f.data->'points') = 'array';

-- ---------- 2. 生产 pdirector (运营总监) 补槽1 odirector 经 id 列表获得、生产 id 重排漏授的轨 ----------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'pdirector'
   AND r.deleted = FALSE
   AND m.perms IN (
     'menu:timeline', 'menu:reconcile', 'menu:reconcileexceptions', 'menu:operating',
     'act:operating.view', 'act:reconcile.export'
   )
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         f.data->'points' || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text('["act:reconcile.export"]'::jsonb) AS v(k)
              WHERE NOT f.data->'points' @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key = 'pdirector'
   AND jsonb_typeof(f.data->'points') = 'array';
