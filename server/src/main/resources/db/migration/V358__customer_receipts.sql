-- =====================================================================
-- V358__customer_receipts.sql — 客户回款单笔/批量确认与到账记录 (reconcile ticket 05)
--   * fin_receivable_receipt: 每笔实际到账一行 (本期一张应收单一次全额确认一行; 独立成表
--     保留以后支持同一应收单多笔到账的扩展空间); 记录实际到账日 received_on 与确认时金额/
--     客户/项目快照, 回款按实际到账日所在自然月归集并沿用应收单项目归属;
--   * fin_receivable_receipt_batch: 同一客户一次转账批量付清多张跨项目应收单的批次头,
--     保存该笔转账总额以核对各单合计; 项目/月份回款只按明细行 fin_receivable_receipt 统计,
--     转账总额不二次计入;
--   * 两张表均为 append-only (无 updated_*/deleted), 由业务事务写入, 历史只追加;
--   * 新读键 receipts.amount 沿用 fieldAcl 金额 HIDE 登记, 为七个 money 基线补 VISIBLE。
-- =====================================================================

CREATE TABLE fin_receivable_receipt_batch (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id     BIGINT        NOT NULL,
    customer_name   VARCHAR(200)  NOT NULL DEFAULT '',
    received_on     DATE          NOT NULL,
    transfer_amount NUMERIC(16,2) NOT NULL,
    receipt_count   INTEGER       NOT NULL,
    operator_name   VARCHAR(100)  NOT NULL,
    created_by      BIGINT,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_fin_receivable_receipt_batch_amount CHECK (transfer_amount > 0),
    CONSTRAINT ck_fin_receivable_receipt_batch_count CHECK (receipt_count > 0)
);
CREATE INDEX idx_fin_receivable_receipt_batch_received
    ON fin_receivable_receipt_batch (received_on, customer_id);
COMMENT ON TABLE fin_receivable_receipt_batch IS '客户回款批量确认批次 (同一客户一次转账; 转账总额仅作核对依据, 不二次计入回款)';
COMMENT ON COLUMN fin_receivable_receipt_batch.customer_id IS '客户 (cus_customer.id; 批次内各应收单同属该客户)';
COMMENT ON COLUMN fin_receivable_receipt_batch.received_on IS '实际到账日 (批次内各单共用)';
COMMENT ON COLUMN fin_receivable_receipt_batch.transfer_amount IS '本笔转账金额 (须等于选中各应收单合计)';
COMMENT ON COLUMN fin_receivable_receipt_batch.receipt_count IS '本次批量确认的应收单/回款行数';
COMMENT ON COLUMN fin_receivable_receipt_batch.operator_name IS '确认操作人显示名';

CREATE TABLE fin_receivable_receipt (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    receivable_id   BIGINT        NOT NULL,
    receivable_code VARCHAR(32)   NOT NULL,
    customer_id     BIGINT        NOT NULL,
    project_id      BIGINT,
    amount          NUMERIC(16,2) NOT NULL,
    received_on     DATE          NOT NULL,
    batch_id        BIGINT,
    source          VARCHAR(16)   NOT NULL DEFAULT 'SINGLE',
    operator_name   VARCHAR(100)  NOT NULL,
    created_by      BIGINT,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_fin_receivable_receipt_amount CHECK (amount > 0),
    CONSTRAINT ck_fin_receivable_receipt_source CHECK (source IN ('SINGLE', 'BATCH'))
);
CREATE INDEX idx_fin_receivable_receipt_receivable ON fin_receivable_receipt (receivable_id);
CREATE INDEX idx_fin_receivable_receipt_received ON fin_receivable_receipt (received_on, project_id);
CREATE INDEX idx_fin_receivable_receipt_batch ON fin_receivable_receipt (batch_id) WHERE batch_id IS NOT NULL;
COMMENT ON TABLE fin_receivable_receipt IS '客户回款到账记录 (append-only; 按实际到账日所在月与应收单项目归集; 本期每张应收单一次全额确认一行, 表结构预留多笔到账)';
COMMENT ON COLUMN fin_receivable_receipt.receivable_id IS '应收单 (fin_receivable.id)';
COMMENT ON COLUMN fin_receivable_receipt.receivable_code IS '应收单号快照 (AR-yymm-NN)';
COMMENT ON COLUMN fin_receivable_receipt.customer_id IS '客户快照 (cus_customer.id)';
COMMENT ON COLUMN fin_receivable_receipt.project_id IS '项目归属快照 (沿用应收单项目; 历史无项目应收单可空)';
COMMENT ON COLUMN fin_receivable_receipt.amount IS '实际到账金额 (本期=应收单全额, 入账到分)';
COMMENT ON COLUMN fin_receivable_receipt.received_on IS '实际到账日 (归入该日所在自然月; 非操作当天)';
COMMENT ON COLUMN fin_receivable_receipt.batch_id IS '批量确认批次 (fin_receivable_receipt_batch.id; 单笔为空)';
COMMENT ON COLUMN fin_receivable_receipt.source IS 'SINGLE 单笔确认 / BATCH 批量确认';
COMMENT ON COLUMN fin_receivable_receipt.operator_name IS '确认操作人显示名';

UPDATE sys_field_data SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
  "receipts.amount":"VISIBLE"}'::jsonb)
WHERE biz_object IN (
  'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
  'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance', 'sysadmin.field_acl_base.gm',
  'sysadmin.field_acl_base.pdirector', 'sysadmin.field_acl_base.odirector');
