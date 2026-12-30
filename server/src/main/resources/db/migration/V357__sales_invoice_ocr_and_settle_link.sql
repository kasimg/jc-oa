-- =====================================================================
-- V357__sales_invoice_ocr_and_settle_link.sql — 销项发票 OCR 校正、单项目归属与结算关联 (reconcile ticket 04)
--   * fin_invoice 增补票面购销双方名称/税号 (seller_name/seller_tax_id = 开票主体, 独立于供应商打款主体)
--     与单据版本 version; 不含税金额/税额由 DB 生成列改为人工确认列 (保留有依据的票面金额,
--     存量按原公式回填; 应用侧未填时仍按 amount_incl / (1 + tax_rate) 推导并校验三者一致);
--   * fin_invoice_settle_link: 一张销项发票可合并本项目多期客户结算, 每笔结算期至多关联一张有效发票
--     (部分唯一索引防重复与并发抢占); link_amount 记录关联时该笔结算的全部含税金额, 供后续拆票扩展;
--   * 新登记金额字段 (不含税金额/税额/关联金额/收款金额/收款差异/关联明细/原始凭证) 沿用 fieldAcl 金额登记,
--     为七个 money 基线条目补 VISIBLE (与既有 invoices.amount/tax 同档)。
-- =====================================================================

ALTER TABLE fin_invoice ADD COLUMN buyer_name VARCHAR(256);
ALTER TABLE fin_invoice ADD COLUMN buyer_tax_id VARCHAR(64);
ALTER TABLE fin_invoice ADD COLUMN seller_name VARCHAR(256);
ALTER TABLE fin_invoice ADD COLUMN seller_tax_id VARCHAR(64);
ALTER TABLE fin_invoice ADD COLUMN version INTEGER NOT NULL DEFAULT 1;

-- 生成列转可人工确认列 (DROP EXPRESSION 保留存量值); 缺值存量按原生成公式回填
ALTER TABLE fin_invoice ALTER COLUMN amount_excl DROP EXPRESSION;
ALTER TABLE fin_invoice ALTER COLUMN tax_amount DROP EXPRESSION;
UPDATE fin_invoice
SET amount_excl = ROUND(amount_incl / (1 + tax_rate), 2)
WHERE amount_excl IS NULL;
UPDATE fin_invoice
SET tax_amount = amount_incl - COALESCE(amount_excl, ROUND(amount_incl / (1 + tax_rate), 2))
WHERE tax_amount IS NULL;

COMMENT ON COLUMN fin_invoice.buyer_name IS '票面购方名称 (OCR 识别后可人工校正)';
COMMENT ON COLUMN fin_invoice.buyer_tax_id IS '票面购方税号';
COMMENT ON COLUMN fin_invoice.seller_name IS '票面销售方名称 (我方开票主体, 独立于供应商打款主体)';
COMMENT ON COLUMN fin_invoice.seller_tax_id IS '票面销售方税号';
COMMENT ON COLUMN fin_invoice.version IS '单据版本 (保存后更正递增, 供统一业务时间线记录)';
COMMENT ON COLUMN fin_invoice.amount_excl IS '不含税金额 (人工确认值; 价税合计 = 不含税金额 + 税额)';
COMMENT ON COLUMN fin_invoice.tax_amount IS '税额 (人工确认值; 价税合计 = 不含税金额 + 税额)';

CREATE TABLE fin_invoice_settle_link (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id         BIGINT        NOT NULL,
    settle_customer_id BIGINT        NOT NULL,
    link_amount        NUMERIC(16,2) NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_fin_invoice_settle_link_amount CHECK (link_amount >= 0)
);
CREATE UNIQUE INDEX uk_fin_invoice_settle_link_settle
    ON fin_invoice_settle_link (settle_customer_id) WHERE deleted = FALSE;
CREATE UNIQUE INDEX uk_fin_invoice_settle_link_invoice_settle
    ON fin_invoice_settle_link (invoice_id, settle_customer_id) WHERE deleted = FALSE;
CREATE INDEX idx_fin_invoice_settle_link_invoice
    ON fin_invoice_settle_link (invoice_id) WHERE deleted = FALSE;
COMMENT ON TABLE fin_invoice_settle_link IS '销项发票↔客户结算期关联 (一笔结算期至多关联一张有效发票; link_amount 保留关联时全额含税金额)';
COMMENT ON COLUMN fin_invoice_settle_link.invoice_id IS '销项发票 (fin_invoice.id, direction=1)';
COMMENT ON COLUMN fin_invoice_settle_link.settle_customer_id IS '客户结算期 (settle_customer.id)';
COMMENT ON COLUMN fin_invoice_settle_link.link_amount IS '关联时自动记录该笔结算期的全部含税金额 (保留以便以后拆票)';

UPDATE sys_field_data SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
  "invoices.amountExcl":"VISIBLE","invoices.taxAmount":"VISIBLE","invoices.linkedAmount":"VISIBLE",
  "invoices.links":"VISIBLE","invoices.source":"VISIBLE","invoices.receivableAmount":"VISIBLE",
  "invoices.receiptDiff":"VISIBLE"}'::jsonb)
WHERE biz_object IN (
  'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
  'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance', 'sysadmin.field_acl_base.gm',
  'sysadmin.field_acl_base.pdirector', 'sysadmin.field_acl_base.odirector');
