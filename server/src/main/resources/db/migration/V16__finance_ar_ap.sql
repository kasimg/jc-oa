-- V16: 财务·应收应付 (t2.3, 对齐 app finance-ar-ap.js; 口径基线 db/04 §发票/AR, 本仓 SMALLINT 状态机)
--   fin_invoice      发票 (销项开票流; 不含税/税额 生成列; 进项列留全 UI 随 t2.4/t2.6)
--   fin_receivable   应收 (三态 整理中→已录入→已回款; 超期=status<2 且 due_on<今天)
--   fin_ar_dunning   催收留痕 (append-only, 计次由明细表)
--   fin_ar_log       应收状态留痕 (append-only)
--   划界: 合同节点挂载列已留 (contract_id/term_key, UI 随 t2.7); 客户结算单以文件名留痕
--   (附件设施后换挂); 付款待办/流水回传 t2.6; 报销 t2.5; 红冲留痕 t2.4。见 docs/specs/finance-ar-ap.md

CREATE TABLE fin_invoice (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_no   VARCHAR(64)   NOT NULL,
    direction    SMALLINT      NOT NULL, -- 1 销项 2 进项
    invoice_type VARCHAR(20)   NOT NULL, -- 专票/普票 (app DICT.invType)
    issued_on    DATE          NOT NULL,
    amount_incl  NUMERIC(16,2) NOT NULL, -- 价税合计 (含税)
    tax_rate     NUMERIC(6,4)  NOT NULL,
    amount_excl  NUMERIC(16,2) GENERATED ALWAYS AS (ROUND(amount_incl / (1 + tax_rate), 2)) STORED,
    tax_amount   NUMERIC(16,2) GENERATED ALWAYS AS (amount_incl - ROUND(amount_incl / (1 + tax_rate), 2)) STORED,
    deduct_type  SMALLINT      NOT NULL DEFAULT 1, -- 1 全额抵扣 2 不抵扣 3 待认证
    pay_state    SMALLINT      NOT NULL DEFAULT 0, -- 0 未收款 1 已收款 2 红冲
    customer_id  BIGINT,
    project_id   BIGINT,
    supplier_id  BIGINT,             -- 进项: 销方
    remark       VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_fin_invoice_no UNIQUE (invoice_no, direction),
    CONSTRAINT ck_fin_invoice_rate CHECK (tax_rate >= 0 AND tax_rate < 1)
);
CREATE INDEX idx_fin_invoice_customer ON fin_invoice (customer_id, issued_on);
COMMENT ON TABLE fin_invoice IS '发票 (db/04 invoices; 红冲=负数金额, 派生列自动抵扣口径; BR-AR-2 留痕随 t2.4)';

CREATE TABLE fin_receivable (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code          VARCHAR(32)   NOT NULL, -- AR-YYMM-NNN
    customer_id   BIGINT        NOT NULL,
    customer_name VARCHAR(200)  NOT NULL, -- 快照
    project_id    BIGINT,
    project_name  VARCHAR(200),           -- 快照
    invoice_id    BIGINT,
    invoice_no    VARCHAR(64),            -- 快照
    amount        NUMERIC(16,2) NOT NULL,
    status        SMALLINT      NOT NULL DEFAULT 0, -- 0 整理中 1 已录入 2 已回款
    due_on        DATE,                   -- 约定回款日 (超期判定)
    received_on   DATE,
    contract_id   BIGINT,                 -- 差异 #1: 挂载随 t2.7
    term_key      VARCHAR(64),
    cust_bill_name VARCHAR(255),          -- 差异 #2: 客户结算单文件名留痕
    cust_bill_uploaded_by_name VARCHAR(100),
    cust_bill_uploaded_at TIMESTAMPTZ,
    remark        VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_fin_receivable_code UNIQUE (code),
    CONSTRAINT ck_fin_receivable_amount CHECK (amount > 0)
);
CREATE INDEX idx_fin_receivable_status ON fin_receivable (status, due_on);
CREATE INDEX idx_fin_receivable_customer ON fin_receivable (customer_id);
COMMENT ON TABLE fin_receivable IS '应收 (db/04 receivables; 商务手动录入无外部确认 BR-AR-1; 与 AP 侧结算单严格区分)';

CREATE TABLE fin_ar_dunning (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    receivable_id BIGINT       NOT NULL,
    method        SMALLINT     NOT NULL, -- 1 电话 2 邮件 3 企微 4 上门
    content       VARCHAR(500) NOT NULL,
    promised_on   DATE,
    operator_name VARCHAR(100) NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_fin_ar_dunning ON fin_ar_dunning (receivable_id, id DESC);
COMMENT ON TABLE fin_ar_dunning IS '催收留痕 (db/04 receivable_dunnings; 仅超期可催, service 校验)';

CREATE TABLE fin_ar_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    receivable_id BIGINT       NOT NULL,
    action        VARCHAR(50)  NOT NULL, -- CREATE/ENTRY_DONE/RECEIVE/CUST_BILL/INVOICE
    detail        VARCHAR(500),
    operator_name VARCHAR(100) NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_fin_ar_log ON fin_ar_log (receivable_id, id DESC);
COMMENT ON TABLE fin_ar_log IS '应收状态留痕 (录入完成/确认收款/结算单上传/开票生成; append-only)';

-- ---------------------------------------------------------------------
-- 菜单/权限点: 财务管理 (AR 录入=商务; 开票=商务/财务; 确认收款=财务; 催收=商务/财务)
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (240, 0,   '财务管理',    1, '/finance', 'finance/index', 'finance:list',    40, 0, 0),
    (241, 240, 'AR手动录入', 2, NULL, NULL, 'finance:entry',   10, 0, 0),
    (242, 240, '开票',       2, NULL, NULL, 'finance:invoice', 20, 0, 0),
    (243, 240, '确认收款',   2, NULL, NULL, 'finance:receipt', 30, 0, 0),
    (244, 240, '催收',       2, NULL, NULL, 'finance:dunning', 40, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 240), (1, 241), (1, 242), (1, 243), (1, 244),
    (2, 240), (2, 241), (2, 242), (2, 244),
    (3, 240),
    (5, 240), (5, 241), (5, 242), (5, 243), (5, 244),
    (7, 240), (7, 241), (7, 242);
