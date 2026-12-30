-- =====================================================================
-- V434__settle_customer_split_lines.sql — 同一客户计价项支持多行客户结算明细 (ticket 08)
--   * 同一客户结算期内同一客户计价行/组合行可保留多条独立明细 (分批/周次/月内不同价),
--     每条明细以 settle_customer_line.id 为身份, 更正原位更新保留行 id 与计价条件快照;
--   * 撤销 V393 / V321 的一行唯一索引, 保留 (customer_id, ...) 普通查询索引; 不改历史数据.
-- =====================================================================

DROP INDEX IF EXISTS uk_settle_customer_line_cp;
DROP INDEX IF EXISTS uk_settle_customer_line_combo;

COMMENT ON COLUMN settle_customer_line.customer_pricing_id IS
    '客户计价行归属快照 (prj_customer_pricing.id; 同一客户计价行可多条有效明细, 以行 id 区分)';
COMMENT ON COLUMN settle_customer_line.combination_row_id IS
    '计价组合行 (prj_pricing.id; 同一组合行可多条有效明细, 以行 id 区分)';
