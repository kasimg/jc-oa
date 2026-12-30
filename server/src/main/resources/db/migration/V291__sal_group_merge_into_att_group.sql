-- =====================================================================
-- V291__sal_group_merge_into_att_group.sql — 薪资组并入考勤组 (方案 v2 第一刀, D1/D2/D4/D6)
--   1) hros_sal_group 退为「考勤组的薪资配置」载体: 增 att_group_id 绑定列, 唯一性 = 未删行内唯一
--      (partial unique WHERE deleted = FALSE); 已删行绑定列可为空、不占唯一位。
--   2) 存量回填: 只对未删薪资组, 按「未删成员集与某未删考勤组完全一致」回填; 存在零匹配或多匹配
--      (无法唯一回填)的未删薪资组则抛错中断升级, 错误信息列出组名与匹配数。
--   3) 原薪资组成员表 hros_sal_group_member 与圈定部门列 scope_department_ids 退役; 独立组名
--      与启用开关同时退役 (组名 = 考勤组名, 启用 = 考勤组启用; 方案 D4/D5)。
--   4) 权限点 payroll.member.edit 库内退役 (成员写端点下线; sys_role_menu / sys_menu / 载体 points)。
--   口径: 一人全库至多挂一个考勤组 (V108 uk_hros_att_member_employee), 故成员集相等即唯一对位;
--   空成员集组同样按「完全一致」比对 (空对空也算匹配, 多匹配照旧抛错, 不猜)。
-- =====================================================================

ALTER TABLE hros_sal_group ADD COLUMN att_group_id BIGINT;

-- 唯一匹配回填
WITH sal AS (
        SELECT gg.id AS sal_id,
               COALESCE((SELECT array_agg(mem.employee_id ORDER BY mem.employee_id)
                           FROM hros_sal_group_member mem
                          WHERE mem.group_id = gg.id AND mem.deleted = FALSE),
                        ARRAY[]::bigint[]) AS emps
          FROM hros_sal_group gg
         WHERE gg.deleted = FALSE
     ), att AS (
        SELECT ag.id AS att_id,
               COALESCE((SELECT array_agg(am.employee_id ORDER BY am.employee_id)
                           FROM hros_att_group_member am
                          WHERE am.group_id = ag.id AND am.deleted = FALSE),
                        ARRAY[]::bigint[]) AS emps
          FROM hros_att_group ag
         WHERE ag.deleted = FALSE
     ), matched AS (
        SELECT s.sal_id, a.att_id
          FROM sal s
          JOIN att a ON a.emps = s.emps
     ), unique_match AS (
        SELECT m.sal_id, m.att_id
          FROM matched m
         WHERE (SELECT COUNT(*) FROM matched x WHERE x.sal_id = m.sal_id) = 1
           AND (SELECT COUNT(*) FROM matched y WHERE y.att_id = m.att_id) = 1
     )
UPDATE hros_sal_group g
   SET att_group_id = u.att_id
  FROM unique_match u
 WHERE g.id = u.sal_id;

-- 无法唯一回填即中断 (零匹配或多匹配都算), 列出组名与匹配到的考勤组数
DO $$
DECLARE
    missing TEXT;
BEGIN
    SELECT string_agg(format('%s (id=%s, 匹配考勤组数=%s)', g.name, g.id, c.cnt), '; ')
      INTO missing
      FROM hros_sal_group g
      LEFT JOIN LATERAL (
            SELECT COUNT(*) AS cnt
              FROM hros_att_group a
             WHERE a.deleted = FALSE
               AND (SELECT COALESCE(array_agg(m.employee_id ORDER BY m.employee_id),
                                    ARRAY[]::bigint[])
                      FROM hros_sal_group_member m
                     WHERE m.group_id = g.id AND m.deleted = FALSE)
                 = (SELECT COALESCE(array_agg(am.employee_id ORDER BY am.employee_id),
                                    ARRAY[]::bigint[])
                      FROM hros_att_group_member am
                     WHERE am.group_id = a.id AND am.deleted = FALSE)
           ) c ON TRUE
     WHERE g.deleted = FALSE
       AND g.att_group_id IS NULL;
    IF missing IS NOT NULL THEN
        RAISE EXCEPTION '薪资组无法唯一绑定同成员集的考勤组 (成员集须与某未删考勤组完全一致): %', missing;
    END IF;
END $$;

CREATE UNIQUE INDEX uk_hros_sal_group_att ON hros_sal_group (att_group_id) WHERE deleted = FALSE;

DROP TABLE hros_sal_group_member;

ALTER TABLE hros_sal_group
    DROP COLUMN name,
    DROP COLUMN scope_department_ids,
    DROP COLUMN enabled;

COMMENT ON TABLE hros_sal_group IS '考勤组薪资配置 (考勤组×月算薪口径; 至多一份, 可无; 已删行绑定列可为空)';

-- =====================================================================
-- 4) 权限点 payroll.member.edit 库内退役 (成员写端点下线; 照 V212 先例):
--    sys_role_menu 授权行 → sys_menu 按钮行 → 各角色载体 points 数组摘元素 (保序幂等)。
--    后端写面已由 permission-policy 生成链收回, seed 不再种该点; 本段清存量库。
-- =====================================================================

DELETE FROM sys_role_menu
 WHERE menu_id IN (SELECT id FROM sys_menu WHERE perms = 'payroll.member.edit');

DELETE FROM sys_menu WHERE perms IN ('payroll.member.edit');

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         COALESCE((SELECT jsonb_agg(p ORDER BY ord) FROM jsonb_array_elements(data->'points')
                     WITH ORDINALITY AS t(p, ord)
                    WHERE p #>> '{}' <> 'payroll.member.edit'), '[]'::jsonb))
 WHERE biz_object = 'sysadmin.role'
   AND data->'points' IS NOT NULL
   AND jsonb_typeof(data->'points') = 'array'
   AND data->'points' @> '["payroll.member.edit"]'::jsonb;
