-- =====================================================================
-- V340__hr_director_points_grant.sql — 人力资源总监角色补挂四个权限点
--
--   V338/V339 按预置 role_key='hr' 授权；生产/测试库的「人力资源总监」是矩阵同步
--   自定义角色（名称匹配，role_key 非 hr）→ 同样需要挂:
--     act:personnel.employee.edit / act:attendance.leave.manage / act:attendance.balance.edit
--   按角色名匹配（TRIM 兼容空格）；幂等只增；与 seed §23 + perm-matrix addPoints 三处同值
--   （addPoints 防矩阵重跑整替把新点收走）。测试库/无此角色环境 0 行 no-op。
-- =====================================================================

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         (f.data->'points') || '["act:personnel.employee.edit","act:attendance.leave.manage","act:attendance.balance.edit"]'::jsonb,
         TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND TRIM(r.name) = '人力资源总监'
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:personnel.employee.edit","act:attendance.leave.manage","act:attendance.balance.edit"]'::jsonb;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE TRIM(r.name) = '人力资源总监' AND r.deleted = FALSE
   AND m.perms IN ('act:personnel.employee.edit', 'act:attendance.leave.manage',
                   'act:attendance.balance.edit')
 ON CONFLICT (role_id, menu_id) DO NOTHING;