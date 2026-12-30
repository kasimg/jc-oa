-- =====================================================================
-- V441__settle_customer_remark_creator.sql — 客户结算说明与创建人快照 (ticket 07)
--   * settle_customer.remark: 选填结算说明, 更正保留, 与时间线前后值一并留痕;
--   * settle_customer.created_by_name: 创建人显示名快照, 更正/迁月不改写原创建人.
-- =====================================================================

ALTER TABLE settle_customer ADD COLUMN remark TEXT;
ALTER TABLE settle_customer ADD COLUMN created_by_name VARCHAR(100);

COMMENT ON COLUMN settle_customer.remark IS '结算说明 (选填, 更正保留)';
COMMENT ON COLUMN settle_customer.created_by_name IS '创建人显示名快照 (创建时写入, 更正与迁月不改写)';
