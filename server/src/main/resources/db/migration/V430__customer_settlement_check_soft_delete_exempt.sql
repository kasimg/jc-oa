-- =====================================================================
-- V430__customer_settlement_check_soft_delete_exempt.sql — 客户结算非负约束豁免逻辑删行
--   * V393 已落库的 4 条非负 CHECK 严格拒绝软删历史脏行, 存量逻辑删行会阻塞生产启动;
--   * 本迁移重建 4 条约束: deleted = TRUE 豁免, 有效行仍严格非负.
-- =====================================================================

ALTER TABLE settle_customer DROP CONSTRAINT IF EXISTS ck_settle_customer_amount_total;
ALTER TABLE settle_customer ADD CONSTRAINT ck_settle_customer_amount_total
    CHECK (deleted = TRUE OR amount_total >= 0);

ALTER TABLE settle_customer_line DROP CONSTRAINT IF EXISTS ck_settle_customer_line_qty;
ALTER TABLE settle_customer_line ADD CONSTRAINT ck_settle_customer_line_qty
    CHECK (deleted = TRUE OR qty >= 0);

ALTER TABLE settle_customer_line DROP CONSTRAINT IF EXISTS ck_settle_customer_line_ar_price;
ALTER TABLE settle_customer_line ADD CONSTRAINT ck_settle_customer_line_ar_price
    CHECK (deleted = TRUE OR ar_price IS NULL OR ar_price >= 0);

ALTER TABLE settle_customer_line DROP CONSTRAINT IF EXISTS ck_settle_customer_line_amount;
ALTER TABLE settle_customer_line ADD CONSTRAINT ck_settle_customer_line_amount
    CHECK (deleted = TRUE OR amount >= 0);
