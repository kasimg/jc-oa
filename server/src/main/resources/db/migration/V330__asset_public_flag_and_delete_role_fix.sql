-- =====================================================================
-- V330__asset_public_flag_and_delete_role_fix.sql — 2026-12-21 发版补丁刀
--   ① 资产「是否公共」标记列 is_public (纯性质标记: 空调/会议室电视等公用设施, 与权限无关):
--      历史「公共」桶 (V325 按 dict_label=部门名 对不上 → org 置空的那批, 生产 141 件)
--      回填「使用部门=采购部 + is_public=TRUE」(用户 2026-12-21 拍板: 历史公共一律挂采购部)。
--      依赖: 发版前已在生产按对照表把其余 12 条字典标签改写成部门 id (V325 只对「公共」置空),
--      所以此处「org 为空」恰好 = 那 141 件; 槽1 空归属 0 件 → 本段空跑。
--   ② 主数据删除申请 (form_type 2130) 默认流程审批人补生产 role_key 方言 business-director:
--      生产无 bdirector (V327 roleKeys 只有 dev 口径) → 审批人展开 0 人 → empty_node_mode=1 拒发起;
--      并给 business-director 补 3 个删除权限点 (sys_role_menu + 载体 points 双轨)。
--   幂等只增: ADD COLUMN IF NOT EXISTS / 守卫 UPDATE / NOT EXISTS / ON CONFLICT DO NOTHING。
--   与 server/db/seed/auth.sql §19 同值 (Flyway-only 生产只跑迁移, 种子重放终态一致)。
-- =====================================================================

-- ---------- ① 是否公共列 + 历史「公共」桶回填 ----------
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS is_public BOOLEAN NOT NULL DEFAULT FALSE;
COMMENT ON COLUMN asset_item.is_public IS '是否公共 (V330): 空调/会议室电视等公用设施性质标记, 与权限无关; 历史「公共」桶回填 TRUE 并挂采购部';

UPDATE asset_item
   SET org = (SELECT id::text FROM hros_department
               WHERE name = '采购部' AND deleted = FALSE ORDER BY id LIMIT 1),
       is_public = TRUE
 WHERE (org IS NULL OR org = '')
   AND EXISTS (SELECT 1 FROM hros_department WHERE name = '采购部' AND deleted = FALSE);

-- ---------- ② 2130 默认流程审批人补 business-director (生产方言) ----------
UPDATE hros_approval_flow_def
   SET tree = jsonb_set(tree, '{0,roleKeys}', (tree->0->'roleKeys') || '["business-director"]'::jsonb, TRUE)
 WHERE form_type = 2130 AND def_kind = 1 AND deleted = FALSE
   AND jsonb_typeof(tree) = 'array'
   AND jsonb_typeof(tree->0->'roleKeys') = 'array'
   AND NOT (tree->0->'roleKeys' @> '["business-director"]'::jsonb);

-- ---------- ③ business-director 补 3 个删除权限点 (双轨同批) ----------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r
  JOIN sys_menu m ON m.perms IN ('act:customer.delete', 'act:project.delete', 'act:supplier.delete')
 WHERE r.role_key = 'business-director' AND r.deleted = FALSE
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:customer.delete","act:project.delete","act:supplier.delete"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key = 'business-director'
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:customer.delete","act:project.delete","act:supplier.delete"]'::jsonb;
