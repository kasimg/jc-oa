-- =====================================================================
-- V343__settle_supplier_reject_point.sql — 供应商角色补结算申请驳回点 (2026-12-23)
--   依据门户反馈「供应商待确认单没有驳回按钮」+ 门户手册「驳回一张结算申请」口径:
--     * 目录里已有 act:settle.reject, 本迁移把该点授 supplier 角色 (门户待确认行驳回对供应商开放);
--     * sys_role_menu + sysadmin.role 载体 points 双轨同批; 幂等只增 (照 V328 形态);
--     * 与 server/db/seed/auth.sql §4/§5 同值.
-- =====================================================================

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r
  JOIN sys_menu m ON m.perms = 'act:settle.reject'
 WHERE r.role_key = 'supplier'
   AND r.deleted = FALSE
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:settle.reject"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key = 'supplier'
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:settle.reject"]'::jsonb;
