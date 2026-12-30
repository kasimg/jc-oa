-- =====================================================================
-- V442__project_settle_cycle_prune_unconfigured.sql — 项目周期迁移收口 (审计 ticket 03)
--   * V432 回填时对原未配置客户结算周期的既有项目也落了默认 monthly 行;
--     按设计仅原 settle_customer_cycle 已配置客户的项目继承项目周期,
--     未配置项目不落行, 运行期读取仍默认自然月;
--   * 仅清理迁移生成行 (created_by/updated_by 均空), 不误删运行期人工保存的周期。
-- =====================================================================

DELETE FROM settle_project_cycle spc
USING prj_project p
WHERE p.id = spc.project_id
  AND p.deleted = FALSE
  AND spc.deleted = FALSE
  AND spc.created_by IS NULL
  AND spc.updated_by IS NULL
  AND NOT EXISTS (
      SELECT 1 FROM settle_customer_cycle c
      WHERE c.customer_id = p.customer_id AND c.deleted = FALSE
  );
