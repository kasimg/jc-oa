-- =====================================================================
-- V465__base_project_perf_rule_and_snapshot.sql — 基地项目绩效规则、变更日志与算薪封账快照 (ticket 08)
--   口径 (ADR-0014 / 08-base-project-perf-seal-snapshot.md):
--     1) base_perf_rule: 按「基地 × 执行计价明细」维护唯一当前绩效规则 (DAILY/MONTHLY, t/b/x, b 允许 0),
--        不设生效月份或月中分段;
--     2) base_perf_rule_log: append-only 规则变更日志 (CREATE / UPDATE / DELETE 前后参数与操作留痕);
--     3) hros_sal_group_month: 新增 seal_version / sealed_at / sealed_by / sealed_by_name 封账版本计数器
--        (供 Ticket 09 工资条批按当前封账版本防重);
--     4) base_payroll_perf_snapshot: 算薪计算依据快照与封账不可变快照 (冻结任务/量结版本/逐人逐日原始量/
--        规则参数/按零计原因/考勤统计/绩效与工资金额).
-- =====================================================================

-- ---------- 1. 基地项目绩效规则表 ----------
CREATE TABLE IF NOT EXISTS base_perf_rule (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by      BIGINT,
    created_at      TIMESTAMP,
    updated_by      BIGINT,
    updated_at      TIMESTAMP,
    deleted         BOOLEAN        NOT NULL DEFAULT FALSE,
    base_id         BIGINT         NOT NULL,
    pricing_detail_id BIGINT       NOT NULL,
    cycle_type      VARCHAR(16)    NOT NULL,
    floor_qty       NUMERIC(14, 2) NOT NULL DEFAULT 0,
    base_perf       NUMERIC(12, 2) NOT NULL DEFAULT 0,
    over_unit_price NUMERIC(20, 8) NOT NULL DEFAULT 0,
    version         INTEGER        NOT NULL DEFAULT 1,
    updated_by_name VARCHAR(50),
    CONSTRAINT ck_base_perf_rule_cycle CHECK (cycle_type IN ('DAILY', 'MONTHLY')),
    CONSTRAINT ck_base_perf_rule_floor CHECK (floor_qty >= 0),
    CONSTRAINT ck_base_perf_rule_base_perf CHECK (base_perf >= 0),
    CONSTRAINT ck_base_perf_rule_over_price CHECK (over_unit_price >= 0),
    CONSTRAINT ck_base_perf_rule_version CHECK (version >= 1)
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_base_perf_rule_base_detail
    ON base_perf_rule (base_id, pricing_detail_id) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_base_perf_rule_base
    ON base_perf_rule (base_id) WHERE deleted = FALSE;

COMMENT ON TABLE base_perf_rule IS '基地项目绩效规则表: 按「基地 × 执行计价明细」维护唯一当前规则，不设生效月份或月中分段';

-- ---------- 2. 基地项目绩效规则变更日志 (append-only) ----------
CREATE TABLE IF NOT EXISTS base_perf_rule_log (
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by             BIGINT,
    created_at             TIMESTAMP,
    rule_id                BIGINT         NOT NULL,
    base_id                BIGINT         NOT NULL,
    pricing_detail_id      BIGINT         NOT NULL,
    action                 VARCHAR(20)    NOT NULL,
    version_before         INTEGER,
    version_after          INTEGER,
    before_cycle_type      VARCHAR(16),
    before_floor_qty       NUMERIC(14, 2),
    before_base_perf       NUMERIC(12, 2),
    before_over_unit_price NUMERIC(20, 8),
    after_cycle_type       VARCHAR(16),
    after_floor_qty        NUMERIC(14, 2),
    after_base_perf        NUMERIC(12, 2),
    after_over_unit_price  NUMERIC(20, 8),
    reason                 VARCHAR(500),
    operator_id            BIGINT,
    operator_name          VARCHAR(50)    NOT NULL DEFAULT '',
    CONSTRAINT ck_base_perf_rule_log_action CHECK (action IN ('CREATE', 'UPDATE', 'DELETE'))
);

CREATE INDEX IF NOT EXISTS idx_base_perf_rule_log_base
    ON base_perf_rule_log (base_id, pricing_detail_id, id DESC);

COMMENT ON TABLE base_perf_rule_log IS '基地项目绩效规则变更日志 (append-only): 记录每次创建/修改/删除的前后参数与操作人';

-- ---------- 3. 计薪批记录新增封账版本计数器 (Ticket 08/09) ----------
ALTER TABLE hros_sal_group_month
    ADD COLUMN IF NOT EXISTS seal_version INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS sealed_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS sealed_by BIGINT,
    ADD COLUMN IF NOT EXISTS sealed_by_name VARCHAR(50);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_hros_sal_group_month_seal_ver'
    ) THEN
        ALTER TABLE hros_sal_group_month
            ADD CONSTRAINT ck_hros_sal_group_month_seal_ver CHECK (seal_version >= 0);
    END IF;
END $$;

COMMENT ON COLUMN hros_sal_group_month.seal_version IS '封账版本号 (V465): 每次计薪封账递增 1, 供工资条批按当前封账版本防重';

-- ---------- 4. 基地薪酬算薪依据与封账不可变快照表 ----------
CREATE TABLE IF NOT EXISTS base_payroll_perf_snapshot (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by     BIGINT,
    created_at     TIMESTAMP,
    updated_by     BIGINT,
    updated_at     TIMESTAMP,
    deleted        BOOLEAN     NOT NULL DEFAULT FALSE,
    base_id        BIGINT      NOT NULL,
    group_id       BIGINT      NOT NULL,
    stat_year      INTEGER     NOT NULL,
    stat_month     INTEGER     NOT NULL,
    ym             VARCHAR(7)  NOT NULL,
    status         VARCHAR(20) NOT NULL,
    seal_version   INTEGER     NOT NULL DEFAULT 0,
    calculated_at  TIMESTAMP   NOT NULL,
    sealed_at      TIMESTAMP,
    sealed_by      BIGINT,
    sealed_by_name VARCHAR(50),
    snapshot_json  JSONB       NOT NULL,
    CONSTRAINT ck_base_payroll_perf_snapshot_ym CHECK (ym ~ '^\d{4}-\d{2}$'),
    CONSTRAINT ck_base_payroll_perf_snapshot_status CHECK (status IN ('CALCULATED', 'SEALED')),
    CONSTRAINT ck_base_payroll_perf_snapshot_seal_ver CHECK (seal_version >= 0)
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_base_payroll_perf_snapshot_group_ym
    ON base_payroll_perf_snapshot (base_id, group_id, stat_year, stat_month) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_base_payroll_perf_snapshot_base_ym
    ON base_payroll_perf_snapshot (base_id, stat_year, stat_month) WHERE deleted = FALSE;

COMMENT ON TABLE base_payroll_perf_snapshot IS '基地薪酬项目绩效算薪依据与封账不可变快照: 算薪写入依据, 封账冻结版本与金额';
