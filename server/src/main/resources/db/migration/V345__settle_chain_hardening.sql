-- =====================================================================
-- V345__settle_chain_hardening.sql — 结算链堵漏 (作废口 / 红冲 / 轮次归档 / 单号唯一)
--   * settle_bill.rounds: 财务驳回轮次归档 JSONB 数组 (默认空数组)
--   * settle_bill_payment.reversed_payment_id: 被冲的原始登记行 id (零外键)
--     + 唯一部分索引 (每笔登记至多冲一次)
--     + 金额约束改: 原始登记行 > 0 / 红冲行 < 0
--   * settle_bill.code 唯一索引: 先预检存量撞号, 有则报错列明细, 不自愈
-- =====================================================================

ALTER TABLE settle_bill ADD COLUMN rounds JSONB NOT NULL DEFAULT '[]';
COMMENT ON COLUMN settle_bill.rounds IS '财务驳回轮次归档 JSONB 数组 [{ver(轮次序号),at,by,result,note,stampFiles,invFiles}] (V345)';

ALTER TABLE settle_bill_payment ADD COLUMN reversed_payment_id BIGINT;
COMMENT ON COLUMN settle_bill_payment.reversed_payment_id IS '被冲的原始登记行 id; NULL=原始登记行, 非空=红冲行 (V345)';
CREATE UNIQUE INDEX uk_settle_bill_payment_reversed ON settle_bill_payment (reversed_payment_id)
    WHERE reversed_payment_id IS NOT NULL;
COMMENT ON INDEX uk_settle_bill_payment_reversed IS '每笔付款登记至多红冲一次 (V345)';

ALTER TABLE settle_bill_payment DROP CONSTRAINT ck_settle_bill_payment_amount;
ALTER TABLE settle_bill_payment ADD CONSTRAINT ck_settle_bill_payment_amount CHECK (
    (reversed_payment_id IS NULL AND amount > 0)
    OR (reversed_payment_id IS NOT NULL AND amount < 0)
);

DO $$
DECLARE
    dup_codes TEXT;
BEGIN
    SELECT string_agg(code, ', ' ORDER BY code) INTO dup_codes
    FROM (
        SELECT code FROM settle_bill GROUP BY code HAVING count(*) > 1
    ) d;
    IF dup_codes IS NOT NULL THEN
        RAISE EXCEPTION 'settle_bill.code 存在重复单号，无法建唯一索引: %', dup_codes;
    END IF;
END $$;

CREATE UNIQUE INDEX uk_settle_bill_code ON settle_bill (code);
COMMENT ON INDEX uk_settle_bill_code IS '结算单单号唯一 (V345; 按单号取单无歧义)';
