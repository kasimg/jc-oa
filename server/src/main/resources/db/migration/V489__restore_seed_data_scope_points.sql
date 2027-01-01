-- =====================================================================
-- V489__restore_seed_data_scope_points.sql — 修正 ADR 0027 合并后的种子角色数据域漂移 (ADR 0028)
--   * 项目页签点按旧 data_scope / BASES[*].scope 补齐:
--       business / hr → act:project.tab.all
--       pa / employee / assetadmin / approval_staff → act:project.tab.pm + act:project.tab.member + act:project.tab.assistant (旧四组并集)
--   * 非项目全量点补齐:
--       hr → act:settle.record.all
--   * 无 all 点角色的分签入口点（各签回退旧「关联项目」可见集）:
--       pm / pa / employee / assetadmin / approval_staff → act:settle.bill.biz
--       assetadmin / approval_staff → act:contract.tab.owner / act:reim.tab.mine
--   * 与 server/db/seed/auth.sql §43 双写同值; sys_role_menu + sys_field_data.points 双轨幂等追加。
-- =====================================================================

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r
  JOIN (VALUES
      ('business', 'act:project.tab.all'),
      ('hr', 'act:project.tab.all'), ('hr', 'act:settle.record.all'),
      ('approval_staff', 'act:project.tab.pm'), ('approval_staff', 'act:project.tab.member'),
      ('approval_staff', 'act:project.tab.assistant'), ('approval_staff', 'act:contract.tab.owner'),
      ('approval_staff', 'act:reim.tab.mine'), ('approval_staff', 'act:settle.bill.biz'),
      ('pa', 'act:project.tab.pm'), ('pa', 'act:project.tab.member'), ('pa', 'act:project.tab.assistant'),
      ('pa', 'act:settle.bill.biz'),
      ('employee', 'act:project.tab.pm'), ('employee', 'act:project.tab.member'),
      ('employee', 'act:project.tab.assistant'), ('employee', 'act:settle.bill.biz'),
      ('assetadmin', 'act:project.tab.pm'), ('assetadmin', 'act:project.tab.member'),
      ('assetadmin', 'act:project.tab.assistant'), ('assetadmin', 'act:contract.tab.owner'),
      ('assetadmin', 'act:reim.tab.mine'), ('assetadmin', 'act:settle.bill.biz'),
      ('pm', 'act:settle.bill.biz')
  ) AS g(role_key, perms) ON r.role_key = g.role_key AND r.deleted = FALSE
  JOIN sys_menu m ON m.perms = g.perms
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         (f.data->'points') || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text(g.points) AS v(k)
              WHERE NOT f.data->'points' @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
  FROM sys_role r,
       (VALUES
           ('business', '["act:project.tab.all"]'::jsonb),
           ('hr', '["act:project.tab.all", "act:settle.record.all"]'::jsonb),
           ('approval_staff', '["act:project.tab.pm", "act:project.tab.member", "act:project.tab.assistant", "act:contract.tab.owner", "act:reim.tab.mine", "act:settle.bill.biz"]'::jsonb),
           ('pa', '["act:project.tab.pm", "act:project.tab.member", "act:project.tab.assistant", "act:settle.bill.biz"]'::jsonb),
           ('employee', '["act:project.tab.pm", "act:project.tab.member", "act:project.tab.assistant", "act:settle.bill.biz"]'::jsonb),
           ('assetadmin', '["act:project.tab.pm", "act:project.tab.member", "act:project.tab.assistant", "act:contract.tab.owner", "act:reim.tab.mine", "act:settle.bill.biz"]'::jsonb),
           ('pm', '["act:settle.bill.biz"]'::jsonb)
       ) AS g(role_key, points)
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key = g.role_key
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array';
