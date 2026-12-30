-- =====================================================================
-- V459__base_internal_settlement.sql — 基地内部结算月单、明细与更正留痕 (ticket 05)
--   * base_internal_settlement: 按「项目 × 基地 × 自然月」唯一月单（首行保存自动创建、永不物理删）
--   * base_internal_settlement_line: 基地内部结算明细（关联执行计价明细 id、单价 NUMERIC(20,8)、
--       系数 % 0..100 默认 100、奖惩、OaMoneyUtils 入账金额、软删支持）
--   * base_internal_settlement_log: append-only 更正留痕（记录操作人、时刻、原因、前后快照与月单总额变动）
-- =====================================================================

-- ---------- 1. 基地内部结算唯一月单主表 ----------
CREATE TABLE IF NOT EXISTS base_internal_settlement (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by        BIGINT,
    created_at        TIMESTAMP,
    updated_by        BIGINT,
    updated_at        TIMESTAMP,
    deleted           BOOLEAN        NOT NULL DEFAULT FALSE,
    project_id        BIGINT         NOT NULL,
    project_code      VARCHAR(100)   NOT NULL DEFAULT '',
    project_name      VARCHAR(200)   NOT NULL DEFAULT '',
    base_id           BIGINT         NOT NULL,
    base_name         VARCHAR(200)   NOT NULL DEFAULT '',
    attribution_month VARCHAR(7)     NOT NULL,
    active_line_count INTEGER        NOT NULL DEFAULT 0,
    amount_total      NUMERIC(18, 2) NOT NULL DEFAULT 0,
    version           INTEGER        NOT NULL DEFAULT 1,
    CONSTRAINT ck_base_int_settle_month CHECK (attribution_month ~ '^\d{4}-\d{2}$'),
    CONSTRAINT ck_base_int_settle_line_cnt CHECK (active_line_count >= 0),
    CONSTRAINT ck_base_int_settle_version CHECK (version >= 1)
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_base_internal_settlement_pbm
    ON base_internal_settlement (project_id, base_id, attribution_month) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_base_internal_settlement_base_month
    ON base_internal_settlement (base_id, attribution_month) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_base_internal_settlement_proj_month
    ON base_internal_settlement (project_id, attribution_month) WHERE deleted = FALSE;

COMMENT ON TABLE base_internal_settlement IS
    '基地内部结算月单（项目 × 基地 × 自然月唯一，首行保存自动创建、末行软删保留主表与历史）';

-- ---------- 2. 基地内部结算明细行表 ----------
CREATE TABLE IF NOT EXISTS base_internal_settlement_line (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by        BIGINT,
    created_at        TIMESTAMP,
    updated_by        BIGINT,
    updated_at        TIMESTAMP,
    deleted           BOOLEAN        NOT NULL DEFAULT FALSE,
    settlement_id     BIGINT         NOT NULL,
    project_id        BIGINT         NOT NULL,
    base_id           BIGINT         NOT NULL,
    attribution_month VARCHAR(7)     NOT NULL,
    pricing_detail_id BIGINT         NOT NULL,
    stage             VARCHAR(100)   NOT NULL DEFAULT '',
    data_type         VARCHAR(100)   NOT NULL DEFAULT '',
    unit              VARCHAR(50)    NOT NULL DEFAULT '',
    queue             VARCHAR(100)   NOT NULL DEFAULT '',
    ref_daily_qty     NUMERIC(18, 4) NOT NULL DEFAULT 0,
    approved_qty      NUMERIC(18, 4) NOT NULL DEFAULT 0,
    unit_price        NUMERIC(20, 8) NOT NULL DEFAULT 0,
    coef              INTEGER        NOT NULL DEFAULT 100,
    bonus             NUMERIC(18, 2) NOT NULL DEFAULT 0,
    raw_amount        NUMERIC(28, 12) NOT NULL DEFAULT 0,
    line_amount       NUMERIC(18, 2) NOT NULL DEFAULT 0,
    rule_version      VARCHAR(32)    NOT NULL DEFAULT 'MONEY_RULE_V1',
    calc_basis        JSONB,
    remark            VARCHAR(500)   NOT NULL DEFAULT '',
    CONSTRAINT ck_base_int_settle_line_month CHECK (attribution_month ~ '^\d{4}-\d{2}$'),
    CONSTRAINT ck_base_int_settle_line_qty CHECK (approved_qty >= 0),
    CONSTRAINT ck_base_int_settle_line_price CHECK (unit_price >= 0),
    CONSTRAINT ck_base_int_settle_line_coef CHECK (coef >= 0 AND coef <= 100)
);

CREATE INDEX IF NOT EXISTS idx_base_internal_settlement_line_sid
    ON base_internal_settlement_line (settlement_id) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_base_internal_settlement_line_detail
    ON base_internal_settlement_line (project_id, pricing_detail_id) WHERE deleted = FALSE;

COMMENT ON TABLE base_internal_settlement_line IS
    '基地内部结算明细行（引用执行计价明细 id、单价高精度、严格按 OaMoneyUtils 单次取分）';

-- ---------- 3. 基地内部结算更正留痕表 (append-only) ----------
CREATE TABLE IF NOT EXISTS base_internal_settlement_log (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by          BIGINT,
    created_at          TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    settlement_id       BIGINT         NOT NULL,
    line_id             BIGINT,
    action              VARCHAR(32)    NOT NULL,
    reason              VARCHAR(500)   NOT NULL DEFAULT '',
    before_snapshot     JSONB,
    after_snapshot      JSONB,
    header_total_before NUMERIC(18, 2) NOT NULL DEFAULT 0,
    header_total_after  NUMERIC(18, 2) NOT NULL DEFAULT 0,
    operator_id         BIGINT,
    operator_name       VARCHAR(100)   NOT NULL DEFAULT '',
    CONSTRAINT ck_base_int_settle_log_action CHECK (action IN ('CREATE_LINE', 'UPDATE_LINE', 'DELETE_LINE'))
);

CREATE INDEX IF NOT EXISTS idx_base_internal_settlement_log_sid
    ON base_internal_settlement_log (settlement_id, id DESC);

COMMENT ON TABLE base_internal_settlement_log IS
    '基地内部结算明细追加/更正/软删除审计留痕（append-only 禁删改）';
