-- =====================================================================
-- V385__direct_expense_pending_public__direct_expense_pending_public.sql — 财务直接费用、待归属与公司公共费用及多凭证去重 (ticket 05)
--   * fin_expense: 费用记录当前有效版本 (kind project 项目专项费用 / pending 待归属费用 /
--     public 公司公共费用); 项目专项费用按 attribution_month 计入其他应付; 待归属/公共不计入任何项目;
--     amount 保存当前有效金额 (更正/退款后更新, 原值留在 fin_expense_log 前后快照);
--     paid_on/paid_amount 记录实际收付日期与金额 (现金流按真实日期, 流水核销优先、单据只补未核销部分)。
--   * fin_expense_log: 费用流转与更正留痕 (append-only; CREATE/CORRECT/REFUND/ATTRIBUTE/PAY/LINK),
--     保留变更原因与变更前后快照, 关联原费用记录。
--   * fin_expense_voucher: 同一笔费用关联发票/项目报销单/其他补充凭证; 报销单关联后由费用行统一计成本,
--     结算域报销投影排除已被有效费用关联的报销单, 避免其他应付重复计入。银行流水核销仍走
--     bank_flow_match (doc_code = 费用单号), 费用实付行只补流水未核销部分。
--   * 幂等: CREATE TABLE IF NOT EXISTS / CREATE INDEX IF NOT EXISTS。
-- =====================================================================

CREATE TABLE IF NOT EXISTS fin_expense (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code              VARCHAR(32)   NOT NULL,
    kind              VARCHAR(16)   NOT NULL,
    project_id        BIGINT,
    project_code      VARCHAR(64)   NOT NULL DEFAULT '',
    project_name      VARCHAR(256)  NOT NULL DEFAULT '',
    attribution_month VARCHAR(7),
    occurred_on       DATE,
    amount            NUMERIC(16,2) NOT NULL,
    category          VARCHAR(64)   NOT NULL DEFAULT '',
    payee             VARCHAR(200)  NOT NULL DEFAULT '',
    remark            TEXT          NOT NULL DEFAULT '',
    paid_on           DATE,
    paid_amount       NUMERIC(16,2),
    version           INTEGER       NOT NULL DEFAULT 1,
    created_by        BIGINT,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by        BIGINT,
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted           BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_fin_expense_kind CHECK (kind IN ('project', 'pending', 'public')),
    CONSTRAINT ck_fin_expense_amount CHECK (amount >= 0),
    CONSTRAINT ck_fin_expense_paid_amount CHECK (paid_amount IS NULL OR paid_amount >= 0),
    CONSTRAINT ck_fin_expense_version CHECK (version >= 1)
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_fin_expense_code ON fin_expense (code);
CREATE INDEX IF NOT EXISTS idx_fin_expense_project ON fin_expense (project_id, attribution_month);
CREATE INDEX IF NOT EXISTS idx_fin_expense_kind ON fin_expense (kind);
COMMENT ON TABLE fin_expense IS '财务费用当前有效记录 (项目专项/待归属/公司公共; 变更历史在 fin_expense_log)';
COMMENT ON COLUMN fin_expense.code IS '费用单号 FY+8 位 [A-Z0-9]';
COMMENT ON COLUMN fin_expense.kind IS 'project 项目专项费用 / pending 待归属费用 / public 公司公共费用';
COMMENT ON COLUMN fin_expense.attribution_month IS '费用归属月 yyyy-MM (项目专项按此计入其他应付; 默认取发生月份)';
COMMENT ON COLUMN fin_expense.amount IS '当前有效费用金额 (入账到分; 退款/更正后更新, 原值在留痕)';
COMMENT ON COLUMN fin_expense.paid_on IS '实际收付日期 (现金流按真实日期; 空 = 未记录实际收付)';
COMMENT ON COLUMN fin_expense.paid_amount IS '实际收付金额 (流水核销优先, 单据只补未核销部分)';

CREATE TABLE IF NOT EXISTS fin_expense_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    expense_id    BIGINT        NOT NULL,
    action        VARCHAR(16)   NOT NULL,
    reason        TEXT          NOT NULL DEFAULT '',
    before_json   JSONB         NOT NULL DEFAULT '{}'::jsonb,
    after_json    JSONB         NOT NULL DEFAULT '{}'::jsonb,
    operator_name VARCHAR(128)  NOT NULL DEFAULT '',
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_fin_expense_log_action CHECK (action IN
        ('CREATE', 'CORRECT', 'REFUND', 'ATTRIBUTE', 'PAY', 'LINK'))
);
CREATE INDEX IF NOT EXISTS idx_fin_expense_log_expense ON fin_expense_log (expense_id, id);
COMMENT ON TABLE fin_expense_log IS '费用流转/更正/退款/关联凭证留痕 (append-only; 保留原因与前后快照)';
COMMENT ON COLUMN fin_expense_log.before_json IS '变更前快照 (变更/退款/归属调整/收付/关联)';
COMMENT ON COLUMN fin_expense_log.after_json IS '变更后快照 (含受影响项目与月份)';

CREATE TABLE IF NOT EXISTS fin_expense_voucher (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    expense_id   BIGINT        NOT NULL,
    voucher_type VARCHAR(16)   NOT NULL,
    voucher_ref  VARCHAR(200)  NOT NULL,
    voucher_id   BIGINT,
    amount       NUMERIC(16,2),
    note         TEXT          NOT NULL DEFAULT '',
    created_by   BIGINT,
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by   BIGINT,
    updated_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted      BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_fin_expense_voucher_type CHECK (voucher_type IN ('invoice', 'reim', 'other')),
    CONSTRAINT ck_fin_expense_voucher_amount CHECK (amount IS NULL OR amount >= 0)
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_fin_expense_voucher_live
    ON fin_expense_voucher (expense_id, voucher_type, voucher_ref) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_fin_expense_voucher_ref
    ON fin_expense_voucher (voucher_type, voucher_ref) WHERE deleted = FALSE;
COMMENT ON TABLE fin_expense_voucher IS '费用关联凭证 (发票/项目报销单/其他补充凭证; 银行流水核销见 bank_flow_match.doc_code=费用单号)';
COMMENT ON COLUMN fin_expense_voucher.voucher_type IS 'invoice 发票 / reim 项目报销单 / other 其他补充凭证';
COMMENT ON COLUMN fin_expense_voucher.voucher_ref IS '凭证引用 (发票号 / 报销单号 BXM... / 补充凭证说明)';
