-- =====================================================================
-- V433__customer_settlement_month_uniqueness.sql — 客户结算按项目×归属月唯一 (ticket 05)
--   * 以「项目 + 归属月」决定新建资格, 取代按起止日期唯一的旧限制 (ADR-0013);
--   * 升级前已存在的同月多笔存量行保留: 标记 legacy_dup_exempt 豁免新唯一索引,
--     不合并/不删除; 写路径占用校验仍禁止继续新增独立记录;
--   * 新录入/非存量重复行按 (project_id, period) 部分唯一索引兜底并发。
-- =====================================================================

DROP INDEX IF EXISTS uk_settle_customer_project_dates;

ALTER TABLE settle_customer ADD COLUMN legacy_dup_exempt BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE settle_customer sc
SET legacy_dup_exempt = TRUE
WHERE sc.deleted = FALSE
  AND EXISTS (
      SELECT 1 FROM settle_customer other
      WHERE other.project_id = sc.project_id
        AND other.period = sc.period
        AND other.deleted = FALSE
        AND other.id <> sc.id
  );

CREATE UNIQUE INDEX uk_settle_customer_project_month
    ON settle_customer (project_id, period)
    WHERE deleted = FALSE AND legacy_dup_exempt = FALSE;

COMMENT ON COLUMN settle_customer.legacy_dup_exempt IS
    '升级前同月多笔存量行豁免按月唯一索引 (不合并/不删除; 写路径占用校验仍禁止继续新增)';
COMMENT ON INDEX uk_settle_customer_project_month IS
    '项目×归属月仅一条新建/非存量重复客户结算 (逻辑删与升级前同月多笔豁免)';
