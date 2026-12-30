-- =====================================================================
-- V319__settle_bill_payment.sql — 结算单分次付款登记刀 (支付中状态 + 已付/待付台账)
--   * 让号: 原 V296 → V319 (共享 oa-dev2 已被 checkin/考勤线占 V296-301, 2026-12-04 落库未合 main;
--     迁移卫生「后来者让号改大」, 照 V287 让号先例)
--   * settle_bill_payment: 付款登记台账 append-only (一单多笔; 日期+金额+备注+操作人快照,
--     本刀无冲正/改删入口)
--   * settle_bill.paid_amount: 已付合计 (与登记同事务累加; 不变量 = Σ台账记录, 集成测试钉)
--   * status 值域扩 8=支付中 (ck_settle_bill_status 重建); 月中/月末应付列不动,
--     缺口滚动为读侧派生 (登记即滚动, 2026-12-11 拍板)
--   * 存量已付清 (status=3) 回填 paid_amount = amount
-- =====================================================================

CREATE TABLE settle_bill_payment (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    bill_id       BIGINT        NOT NULL,
    pay_date      DATE          NOT NULL,
    amount        NUMERIC(16,2) NOT NULL,
    note          VARCHAR(500),
    operator_name VARCHAR(100)  NOT NULL,
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_settle_bill_payment_amount CHECK (amount > 0)
);
CREATE INDEX idx_settle_bill_payment ON settle_bill_payment (bill_id, id);
COMMENT ON TABLE settle_bill_payment IS '结算单付款登记台账 (append-only 一单多笔; 财务登记日期+金额, 已付合计在 settle_bill.paid_amount, 待付=amount-paid_amount)';

ALTER TABLE settle_bill ADD COLUMN paid_amount NUMERIC(16,2) NOT NULL DEFAULT 0;
COMMENT ON COLUMN settle_bill.paid_amount IS '已付合计 (与 settle_bill_payment 登记同事务累加, = Σ台账; 付清 → status 3)';
ALTER TABLE settle_bill ADD CONSTRAINT ck_settle_bill_paid CHECK (paid_amount >= 0 AND paid_amount <= amount);

ALTER TABLE settle_bill DROP CONSTRAINT ck_settle_bill_status;
ALTER TABLE settle_bill ADD CONSTRAINT ck_settle_bill_status CHECK (status BETWEEN 0 AND 8);
COMMENT ON COLUMN settle_bill.status IS '0 待供应商上传确认 1 待财务确认 2 待付款 3 支付成功 4 支付失败 5 已驳回 6 待财务审批 7 已退回 8 支付中 (分次付款登记, 待付为 0 → 3)';

UPDATE settle_bill SET paid_amount = amount WHERE status = 3 AND deleted = false;