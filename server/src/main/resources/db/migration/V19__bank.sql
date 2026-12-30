-- V19: 银行 (t2.6, 对齐 app bank-batch.js/flow-match.js/finance-misc.js bank+cost 段; 源 db/05+db/04)
--   bank_account      对公账户 (页头账户表, 挂解析规则状态)
--   bank_parse_rule   解析规则 (BR-FLOW-1: 一行一银行, 只管文件怎么读) + 变更留痕
--   bank_pull_batch   导入批次 (BR-FLOW-2: 待确认→已落表/已作废; 未确认不产流水) + 行表
--   bank_flow         流水事实表 (统一落库字段 BR-FLOW-3; 落库不定类 v14 BR-EXP-4/5)
--   bank_flow_match   核销关系 (v12 反查双链, 一笔支出流水最多核销一张单据; 解除=作废不删)
--   bank_flow_correction 流水人工校正留痕 (金额/日期/账户不可改, 附录4)
--   cost              成本台账 (单据侧计入 + 无单据补认 + 系统拆分; 挂 exp_node, 分类树唯一口径)
--   short_loan(+draw) 短期借款 P1 (只读卡片)
--   payment_task      付款待办 (三类合一: 结算拆批/报销, 工资 t3.1; 金额不可改 BR-PAY-3)
--   settle_bill/reim_reimbursement 补 cost 计入快照列 (db/17 BR-EXP-10.4)
--   划界: 工资代付待办与工资分类台账 t3.1; bank_flow_stats 附录4 物化表不建 (导出即时聚合)。
--   见 docs/specs/bank.md

CREATE TABLE bank_account (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    payer      VARCHAR(32)   NOT NULL, -- 公司主体
    bank       VARCHAR(64)   NOT NULL,
    short_name VARCHAR(32)   NOT NULL, -- 账户简称 (解析规则/流水按它对账)
    balance    NUMERIC(18,2) NOT NULL DEFAULT 0, -- 余额快照 (页头现金卡)
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_bank_account_short UNIQUE (short_name)
);
COMMENT ON TABLE bank_account IS '对公账户 (db/05 bank_accounts; 解析规则 acctShort 从这里选)';

CREATE TABLE bank_parse_rule (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(64)   NOT NULL, -- 如: 镇江-工商银行
    bank        VARCHAR(64)   NOT NULL,
    payer       VARCHAR(32)   NOT NULL,
    acct_short  VARCHAR(32)   NOT NULL, -- 对公账户简称 (须在 bank_account)
    fmt         VARCHAR(8)    NOT NULL, -- xlsx / xls / csv
    encoding    VARCHAR(16),            -- csv 时填, 如 gbk
    skip_rows   INT           NOT NULL DEFAULT 0,
    date_col    VARCHAR(64)   NOT NULL,
    payee_col   VARCHAR(64)   NOT NULL,
    opp_acct_col VARCHAR(64),
    serial_col  VARCHAR(64),
    balance_col VARCHAR(64),
    match_cols  JSONB         NOT NULL, -- 备注匹配列数组, 按序拼接为摘要原文
    exp_type    SMALLINT      NOT NULL DEFAULT 1, -- 1 借贷分列 2 借贷标记列 3 交易类型值
    exp_col     VARCHAR(64),
    income_col  VARCHAR(64),
    mark_col    VARCHAR(64),
    mark_value  VARCHAR(64),
    amount_col  VARCHAR(64),
    enabled     BOOLEAN       NOT NULL DEFAULT TRUE,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
COMMENT ON TABLE bank_parse_rule IS '解析规则 (BR-FLOW-1): 字段级表单维护, 只管文件怎么读; 月份偏移是全局参数不进规则';

CREATE TABLE bank_parse_rule_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    rule_id       BIGINT        NOT NULL,
    detail        VARCHAR(500),
    operator_name VARCHAR(100)  NOT NULL,
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_bank_parse_rule_log ON bank_parse_rule_log (rule_id, id DESC);

CREATE TABLE bank_pull_batch (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code          VARCHAR(32)   NOT NULL, -- IB-YYMM-NNN
    rule_id       BIGINT        NOT NULL,
    rule_name     VARCHAR(64)   NOT NULL, -- 快照
    acct_short    VARCHAR(32)   NOT NULL,
    payer         VARCHAR(32)   NOT NULL,
    file_name     VARCHAR(255),
    state         SMALLINT      NOT NULL DEFAULT 0, -- 0 待确认 1 已落表 2 已作废
    months        JSONB         NOT NULL DEFAULT '[]',
    dup_count     INT           NOT NULL DEFAULT 0,
    pending_count INT           NOT NULL DEFAULT 0, -- 落表时支出未分类行数
    operator_name VARCHAR(100)  NOT NULL,
    posted_at     TIMESTAMPTZ,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_bank_pull_batch_code UNIQUE (code)
);
COMMENT ON TABLE bank_pull_batch IS '导入批次 (BR-FLOW-2): 未确认批次不产生任何流水数据; 落表不可撤销';

CREATE TABLE bank_pull_batch_row (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    batch_id    BIGINT        NOT NULL,
    row_no      INT           NOT NULL,
    trade_date  DATE          NOT NULL,
    direction   SMALLINT      NOT NULL, -- 1 支出 2 收入
    amount      NUMERIC(18,2) NOT NULL,
    payee       VARCHAR(255),
    opp_acct    VARCHAR(128),
    summary     TEXT,
    serial_no   VARCHAR(128),
    balance     NUMERIC(18,2),
    excluded    SMALLINT      NOT NULL DEFAULT 0, -- 0 不剔除 1 互转 2 退款 3 贷款本金
    principal   NUMERIC(18,2),
    interest    NUMERIC(18,2),
    auto_mark   VARCHAR(20),  -- 互转/贷款/退款候选 (自动标记, 退款候选不自动剔除)
    created_by  BIGINT,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by  BIGINT,
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted     BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_bank_pull_batch_row ON bank_pull_batch_row (batch_id, row_no);

CREATE TABLE bank_flow (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    bank_account_id BIGINT        NOT NULL,
    batch_id      BIGINT,
    trade_date    DATE          NOT NULL,
    direction     SMALLINT      NOT NULL, -- 1 支出 2 收入
    amount        NUMERIC(18,2) NOT NULL,
    summary       TEXT,
    counterparty  VARCHAR(255),
    opp_acct      VARCHAR(128),
    serial_no     VARCHAR(128),
    balance       NUMERIC(18,2),
    belong_month  CHAR(7),               -- 费用所属月 (工资/水电按全局偏移, BR-FLOW-4)
    excluded      SMALLINT     NOT NULL DEFAULT 0, -- 0 否 1 互转 2 退款 3 贷款本金
    principal     NUMERIC(18,2),
    interest      NUMERIC(18,2),
    loan_of_id    BIGINT,                -- 利息行回指本金行 (BR-EXP-8 拆分)
    node_id       BIGINT,                -- 分类 (落库留空; 单据带出/补认才有)
    src           SMALLINT     NOT NULL DEFAULT 0, -- 0 无 1 无单据补认 2 系统拆分 3 工资校正 4 财务指定
    corrected     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_bank_flow_date ON bank_flow (bank_account_id, trade_date);
CREATE INDEX idx_bank_flow_node ON bank_flow (node_id);
COMMENT ON TABLE bank_flow IS '清洗后流水事实表 (BR-FLOW-3 统一落库字段); 分类唯一来源=单据侧, 流水不定类';

CREATE TABLE bank_flow_match (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    flow_id       BIGINT        NOT NULL,
    kind          SMALLINT      NOT NULL, -- 1 结算 2 报销
    doc_id        BIGINT,
    doc_code      VARCHAR(48),           -- 快照
    mode          VARCHAR(30)   NOT NULL, -- 单号直配/结算链/报销链/财务补挂/兜底·非项目支出
    conf          INT           NOT NULL DEFAULT 0,
    alloc         JSONB         NOT NULL DEFAULT '[]', -- [{projectId, projectName, amount}]
    note          VARCHAR(500),
    operator_name VARCHAR(100)  NOT NULL,
    voided        BOOLEAN       NOT NULL DEFAULT FALSE, -- 解除核销=作废不删
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by    BIGINT,
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted       BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_bank_flow_match_live ON bank_flow_match (flow_id) WHERE voided = FALSE;
COMMENT ON TABLE bank_flow_match IS '核销关系 (v12 反查双链): 核销不定分类, 分类由单据带出; 解除=voided 留痕';

CREATE TABLE bank_flow_correction (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    flow_id       BIGINT        NOT NULL,
    field_name    VARCHAR(32)   NOT NULL, -- summary / counterparty
    old_value     TEXT,
    new_value     TEXT,
    operator_name VARCHAR(100)  NOT NULL,
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_bank_flow_correction ON bank_flow_correction (flow_id, id DESC);

CREATE TABLE cost (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    node_id       BIGINT        NOT NULL, -- 挂 exp_node (分类树唯一口径)
    period        CHAR(7)       NOT NULL, -- 归属月
    amount        NUMERIC(18,2) NOT NULL,
    source        SMALLINT      NOT NULL, -- 1 结算 2 报销 3 无单据补认 4 系统拆分
    project_id    BIGINT,
    project_name  VARCHAR(200),
    flow_id       BIGINT,                -- 来源流水 (拆分/补认)
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by    BIGINT,
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted       BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_cost_period ON cost (period, node_id);
COMMENT ON TABLE cost IS '成本台账 (v14): 单据侧打款确认时按挂点/用途快照计入 + 无单据补认 + 贷款利息拆分';

CREATE TABLE short_loan (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    payer         VARCHAR(32)   NOT NULL,
    contract_no   VARCHAR(64)   NOT NULL,
    bank_name     VARCHAR(64),
    credit_limit  NUMERIC(18,2),
    interest_rate NUMERIC(8,4),
    start_on      DATE,
    end_on        DATE,
    used_amount   NUMERIC(18,2) NOT NULL DEFAULT 0,
    remain_limit  NUMERIC(18,2) GENERATED ALWAYS AS (credit_limit - used_amount) STORED,
    status        VARCHAR(16)   NOT NULL DEFAULT '正常',
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_short_loan_contract UNIQUE (contract_no)
);

CREATE TABLE short_loan_draw (
    id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    loan_id   BIGINT        NOT NULL,
    period    CHAR(7)       NOT NULL,
    amount    NUMERIC(18,2) NOT NULL,
    drawn_on  DATE          NOT NULL
);

CREATE TABLE payment_task (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code          VARCHAR(32)   NOT NULL, -- PT-YYMM-NNN
    kind          SMALLINT      NOT NULL, -- 1 结算 2 报销
    bill_id       BIGINT,
    reim_id       BIGINT,
    doc_code      VARCHAR(48)   NOT NULL, -- 快照 (结算单号/报销单号)
    who_name      VARCHAR(200),           -- 供应商/报销人快照
    payer_name    VARCHAR(128),
    account_snapshot VARCHAR(100),
    bank_snapshot VARCHAR(200),
    period        CHAR(7),
    batch         VARCHAR(8)    NOT NULL DEFAULT '', -- mid / end
    plan_date     DATE          NOT NULL,
    amount        NUMERIC(18,2) NOT NULL,
    status        SMALLINT      NOT NULL DEFAULT 0, -- 0 待付 1 已付 2 失败
    bank_flow_id  BIGINT,
    fail_reason   VARCHAR(500),
    paid_on       DATE,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_payment_task_code UNIQUE (code)
);
CREATE INDEX idx_payment_task_status ON payment_task (status, plan_date);
COMMENT ON TABLE payment_task IS '付款待办 (三类合一, 工资 t3.1): 系统只生成待办, 实际付款线下网银; 金额不可改 BR-PAY-3';

CREATE TABLE bank_param (
    param_key   VARCHAR(32)   NOT NULL PRIMARY KEY,
    param_value JSONB         NOT NULL DEFAULT '[]',
    updated_by  BIGINT,
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);
COMMENT ON TABLE bank_param IS '银行域全局参数 (BR-FLOW-4: 工资/水电月份偏移; 核销窗口 settleWinDays); 不进单银行规则';

INSERT INTO bank_param (param_key, param_value) VALUES ('flowParams', '{"salaryOffset":1,"utilityOffset":1,"settleWinDays":30,"reconDays":30}');

-- 计入快照列 (db/17 BR-EXP-10.4: 打款确认那一刻把挂点/用途抄到单据上, 挂点调整不重算)
ALTER TABLE settle_bill        ADD COLUMN cost_node_id BIGINT;
ALTER TABLE settle_bill        ADD COLUMN cost_at      DATE;
ALTER TABLE reim_reimbursement ADD COLUMN cost_node_id BIGINT;
ALTER TABLE fin_receivable     ADD COLUMN bank_flow_id BIGINT;

-- ---------------------------------------------------------------------
-- 菜单/权限点: 银行流水四 tab + 成本管理; 付款待办动作挂在财务管理下
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (260, 0,   '银行流水',  1, '/finance/bank', 'finance/bank', 'finance:bank',      46, 0, 0),
    (261, 260, '导入批次',  2, NULL, NULL, 'finance:bankImport',  10, 0, 0),
    (262, 260, '解析规则',  2, NULL, NULL, 'finance:bankRule',    20, 0, 0),
    (263, 260, '支出核销',  2, NULL, NULL, 'finance:bankClassify',30, 0, 0),
    (264, 0,   '成本管理',  1, '/finance/cost', 'finance/cost', 'finance:cost', 47, 0, 0),
    (265, 240, '付款确认',  2, NULL, NULL, 'finance:payConfirm',  50, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 260), (1, 261), (1, 262), (1, 263), (1, 264), (1, 265),
    (5, 260), (5, 261), (5, 262), (5, 263), (5, 264), (5, 265),
    (2, 260),           (2, 264),
    (7, 260),           (7, 264),
    (8, 264);
