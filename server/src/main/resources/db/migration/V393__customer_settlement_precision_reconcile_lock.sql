-- =====================================================================
-- V393__customer_settlement_precision_reconcile_lock.sql — 客户结算精度/约束与对账差异乐观锁 (ticket 02)
--   * settle_customer_line.amount 扩宽 NUMERIC(28,12): 存未提前舍入的 qty×ar 完整乘积
--     (单次舍入写入改用 amount×coef/100 HALF_UP 到分 + bonus; 历史已入账 final_amount 不改写);
--   * 客户结算与明细非负检查约束 (头总额/数量/单价/系数前金额);
--   * 基于客户计价行的有效唯一索引 (同一客户结算期一条客户计价行仅一条有效明细);
--   * recon_invoice_diff.lock_version: 补充说明/确认/重新核对 CAS 乐观锁版本 (并发冲突显式报错).
-- =====================================================================

ALTER TABLE settle_customer_line ALTER COLUMN amount TYPE NUMERIC(28,12);
COMMENT ON COLUMN settle_customer_line.amount IS
    '系数前有效金额 = qty×ar 完整乘积 (不提前舍入); 入账取 ROUND(amount×coef/100,2,HALF_UP)+bonus';

ALTER TABLE settle_customer
    ADD CONSTRAINT ck_settle_customer_amount_total CHECK (amount_total >= 0);
ALTER TABLE settle_customer_line
    ADD CONSTRAINT ck_settle_customer_line_qty CHECK (qty >= 0);
ALTER TABLE settle_customer_line
    ADD CONSTRAINT ck_settle_customer_line_ar_price CHECK (ar_price IS NULL OR ar_price >= 0);
ALTER TABLE settle_customer_line
    ADD CONSTRAINT ck_settle_customer_line_amount CHECK (amount >= 0);

CREATE UNIQUE INDEX uk_settle_customer_line_cp
    ON settle_customer_line (customer_id, customer_pricing_id)
    WHERE deleted = FALSE AND customer_pricing_id IS NOT NULL;
COMMENT ON INDEX uk_settle_customer_line_cp IS
    '同一客户结算期同一客户计价行仅一条有效明细 (逻辑删行不占位)';

ALTER TABLE recon_invoice_diff ADD COLUMN lock_version INTEGER NOT NULL DEFAULT 0;
ALTER TABLE recon_invoice_diff
    ADD CONSTRAINT ck_recon_diff_lock_version CHECK (lock_version >= 0);
COMMENT ON COLUMN recon_invoice_diff.lock_version IS
    '乐观锁版本 (补充说明/确认/重新核对按读取版本 CAS 更新, 冲突抛 RCN-0012)';
