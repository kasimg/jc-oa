-- =====================================================================
-- V494__base_portal_perf_and_payroll_freeze.sql — 基地门户 07 号工单
--   1. 为 base_perf_rule 增加 deferred 推迟补入标记，支持建任务时推迟补配绩效规则
--   2. 新增 base_portal_payroll_freeze 计薪封账与批次联动表
--      （与 hros_att_group_month 联合构成统一封账硬冻结守卫数据源，
--       记录 seal_version、电子工资条批状态、发薪批状态与 pay_batch_id）
--   3. 新增 base_portal_payroll_manual_item 初期手动基本工资记录表
-- =====================================================================

-- ---------- A. 绩效规则推迟补入标记 ----------
ALTER TABLE base_perf_rule
    ADD COLUMN IF NOT EXISTS deferred BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN base_perf_rule.deferred IS '是否推迟补入（TRUE 表示待补配，算薪时按 0 计绩效）';

-- ---------- B. 基地门户月度计薪封账与批次联动表 ----------
CREATE TABLE IF NOT EXISTS base_portal_payroll_freeze (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by         BIGINT,
    created_at         TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by         BIGINT,
    updated_at         TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted            BOOLEAN       NOT NULL DEFAULT FALSE,
    zone               INTEGER       NOT NULL DEFAULT 2,
    base_id            BIGINT        NOT NULL,
    ym                 VARCHAR(7)    NOT NULL,
    payroll_sealed     BOOLEAN       NOT NULL DEFAULT FALSE,
    seal_version       INTEGER       NOT NULL DEFAULT 0,
    slip_batch_status  VARCHAR(24)   NOT NULL DEFAULT 'none',
    pay_batch_status   VARCHAR(24)   NOT NULL DEFAULT 'none',
    pay_batch_id       VARCHAR(64)   NOT NULL DEFAULT '',
    sealed_at          TIMESTAMP,
    sealed_by          BIGINT,
    unsealed_at        TIMESTAMP,
    unsealed_by        BIGINT,
    unseal_reason      VARCHAR(500),
    CONSTRAINT ck_bp_payroll_freeze_ym CHECK (ym ~ '^\d{4}-\d{2}$'),
    CONSTRAINT ck_bp_payroll_freeze_seal_ver CHECK (seal_version >= 0)
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_bp_payroll_freeze_base_ym
    ON base_portal_payroll_freeze (zone, base_id, ym)
    WHERE deleted = FALSE;

COMMENT ON TABLE base_portal_payroll_freeze IS '基地门户月度计薪封账与批次联动状态表（配合 hros_att_group_month 与 hros_sal_* 构成硬冻结守卫）';

-- ---------- C. 初期手动填写基本工资项目表 ----------
CREATE TABLE IF NOT EXISTS base_portal_payroll_manual_item (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by     BIGINT,
    created_at     TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by     BIGINT,
    updated_at     TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted        BOOLEAN         NOT NULL DEFAULT FALSE,
    zone           INTEGER         NOT NULL DEFAULT 2,
    base_id        BIGINT          NOT NULL,
    ym             VARCHAR(7)      NOT NULL,
    user_id        BIGINT          NOT NULL,
    base_salary    NUMERIC(14, 2)  NOT NULL DEFAULT 0 CHECK (base_salary >= 0),
    reason         VARCHAR(500),
    operator_id    BIGINT,
    CONSTRAINT ck_bp_payroll_manual_ym CHECK (ym ~ '^\d{4}-\d{2}$')
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_bp_payroll_manual_unique
    ON base_portal_payroll_manual_item (zone, base_id, ym, user_id)
    WHERE deleted = FALSE;

COMMENT ON TABLE base_portal_payroll_manual_item IS '基地门户初期手动基本工资项目表（未封账月份可维护，封账后只读）';
