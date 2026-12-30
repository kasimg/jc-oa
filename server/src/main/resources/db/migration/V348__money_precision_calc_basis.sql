-- =====================================================================
-- V348__money_precision_calc_basis.sql — 金额精度、计算依据与规则版本 (ADR 0005)
--   * 单价列支持 8 位小数 (保留 4 位基数并允许业务所需更高精度);
--     供应商结算行有效金额扩到 12 位小数, 保留数量×执行结算单价的完整乘积, 不提前舍入;
--   * settle_apply_line: final_amount (最终入账金额) / rule_version / calc_basis (计算依据);
--   * settle_customer_line: rule_version / calc_basis (计算依据);
--   * 存量行按当时已入库数值回填 final_amount 与 rule_version='LEGACY', 不回写 amount_total。
-- =====================================================================

ALTER TABLE prj_customer_pricing ALTER COLUMN ar_price TYPE NUMERIC(20,8);
ALTER TABLE prj_pricing ALTER COLUMN ar_price TYPE NUMERIC(20,8);
ALTER TABLE prj_pricing ALTER COLUMN ap_price TYPE NUMERIC(20,8);
ALTER TABLE settle_customer_line ALTER COLUMN ar_price TYPE NUMERIC(20,8);
ALTER TABLE settle_apply_line ALTER COLUMN price TYPE NUMERIC(20,8);
ALTER TABLE settle_apply_line ALTER COLUMN list_price TYPE NUMERIC(20,8);
ALTER TABLE settle_apply_line ALTER COLUMN amount TYPE NUMERIC(28,12);

ALTER TABLE settle_apply_line ADD COLUMN final_amount NUMERIC(16,2);
ALTER TABLE settle_apply_line ADD COLUMN rule_version VARCHAR(32);
ALTER TABLE settle_apply_line ADD COLUMN calc_basis JSONB;
ALTER TABLE settle_customer_line ADD COLUMN rule_version VARCHAR(32);
ALTER TABLE settle_customer_line ADD COLUMN calc_basis JSONB;

UPDATE settle_apply_line
SET final_amount = ROUND(amount * COALESCE(coef, 100) / 100, 2) + COALESCE(bonus, 0),
    rule_version = 'LEGACY'
WHERE final_amount IS NULL;

UPDATE settle_customer_line
SET rule_version = 'LEGACY'
WHERE rule_version IS NULL;

COMMENT ON COLUMN settle_apply_line.price IS '执行结算单价 (保留 4 位或更高业务精度)';
COMMENT ON COLUMN settle_apply_line.amount IS '有效金额 (数量×执行结算单价完整乘积, 或经确认的人工覆盖金额; 不提前舍入)';
COMMENT ON COLUMN settle_apply_line.final_amount IS '最终入账金额 = ROUND(有效金额×coef/100, 2, HALF_UP) + bonus';
COMMENT ON COLUMN settle_apply_line.rule_version IS '计算规则版本 (金额计算依据; 规则升级不改写历史已确认金额)';
COMMENT ON COLUMN settle_apply_line.calc_basis IS '计算依据 JSONB (计算输入/规则版本/舍入前后值/人工调整/最终入账金额)';
COMMENT ON COLUMN settle_customer_line.ar_price IS '承接单价 AR 快照 (保留 4 位或更高业务精度)';
COMMENT ON COLUMN settle_customer_line.rule_version IS '计算规则版本 (客户结算行金额)';
COMMENT ON COLUMN settle_customer_line.calc_basis IS '计算依据 JSONB (数量单价输入/规则版本/舍入前后值/最终入账金额)';
