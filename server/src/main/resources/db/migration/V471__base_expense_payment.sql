-- =====================================================================
-- V471__base_expense_payment.sql — 基地支出收付流水台账 (append-only, ticket 11)
--   * base_expense_payment: 有效需付款基地支出的收付流水（正数付款、负数退款/冲减，禁改删，按流水号防重）
-- =====================================================================

CREATE TABLE IF NOT EXISTS base_expense_payment (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by      BIGINT,
    created_at      TIMESTAMP,
    expense_id      BIGINT         NOT NULL,
    base_id         BIGINT         NOT NULL,
    paid_on         DATE           NOT NULL,
    amount          NUMERIC(18, 2) NOT NULL CHECK (amount <> 0),
    pay_account     VARCHAR(120)   NOT NULL DEFAULT '',
    attachments     JSONB          NOT NULL DEFAULT '[]'::jsonb,
    remark          VARCHAR(500)   NOT NULL DEFAULT '',
    serial_no       VARCHAR(120)   NOT NULL,
    created_by_name VARCHAR(80)    NOT NULL DEFAULT ''
);

CREATE INDEX IF NOT EXISTS idx_base_expense_payment_expense
    ON base_expense_payment (expense_id, paid_on, id);

CREATE INDEX IF NOT EXISTS idx_base_expense_payment_base
    ON base_expense_payment (base_id, paid_on, id);

CREATE UNIQUE INDEX IF NOT EXISTS uk_base_expense_payment_serial_no
    ON base_expense_payment (serial_no);

COMMENT ON TABLE base_expense_payment IS
    '基地支出收付流水台账（append-only 禁改删；正数付款，负数退款/冲减；serial_no 唯一防重）';
