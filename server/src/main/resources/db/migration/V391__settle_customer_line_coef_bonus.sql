-- =====================================================================
-- V391__settle_customer_line_coef_bonus.sql — 客户结算明细系数/奖惩/最终金额
--   * settle_customer_line 新增 coef (0~100 整数, 缺省 100) / bonus (奖+/罚-, 缺省 0) /
--     final_amount (最终入账金额 = ROUND(amount×coef/100, 2, HALF_UP) + bonus);
--   * 存量明细行回填 coef=100 / bonus=0 / final_amount=amount (与旧口径一致);
--   * amount 仍记折前行金额 (ROUND(qty×ar,2)), 下游应收/对账/开票/会计/经营统一消费最终金额.
-- =====================================================================

ALTER TABLE settle_customer_line ADD COLUMN coef INTEGER NOT NULL DEFAULT 100;
ALTER TABLE settle_customer_line ADD COLUMN bonus NUMERIC(16,2) NOT NULL DEFAULT 0;
ALTER TABLE settle_customer_line ADD COLUMN final_amount NUMERIC(16,2);
ALTER TABLE settle_customer_line
    ADD CONSTRAINT ck_settle_customer_line_coef CHECK (coef BETWEEN 0 AND 100);

UPDATE settle_customer_line
SET final_amount = amount
WHERE final_amount IS NULL;

COMMENT ON COLUMN settle_customer_line.coef IS '系数 % (0~100 整数, 缺省 100)';
COMMENT ON COLUMN settle_customer_line.bonus IS '奖惩金额 (奖+/罚-, 缺省 0)';
COMMENT ON COLUMN settle_customer_line.final_amount IS '最终入账金额 = ROUND(amount×coef/100, 2, HALF_UP) + bonus';
