-- =====================================================================
-- V457__base_operating_tasks.sql — 基地经营任务、多任务解除限制与按月版本化量结 (ticket 04)
--   * base_task:
--       - 解除旧 uk_base_task_combo 约束，改以部分唯一索引 uk_base_task_legacy_combo
--         仅约束 LEGACY 老任务，允许 OPERATING 基地经营任务同项目×基地×计价明细建多条任务
--       - 新增 task_type ('LEGACY' | 'OPERATING', 默认 'LEGACY')
--       - 新增 pricing_detail_id (关联 prj_pricing.id 执行计价明细)
--       - 新增 calc_perf (BOOLEAN DEFAULT TRUE, 「计算绩效」/「不计绩效」)
--   * base_op_task_settle / base_op_task_settle_daily:
--       - 基地经营任务各月独立量结与解锁版本快照表，保留全部历史版本
--         (version_no, status ACTIVE/UNLOCKED, 解锁人/时刻/原因) 及逐人逐日原始产量快照
-- =====================================================================

-- ---------- 1. base_task 扩列与局部唯一索引切换 ----------
DROP INDEX IF EXISTS uk_base_task_combo;

ALTER TABLE base_task
    ADD COLUMN IF NOT EXISTS task_type VARCHAR(20) NOT NULL DEFAULT 'LEGACY',
    ADD COLUMN IF NOT EXISTS pricing_detail_id BIGINT,
    ADD COLUMN IF NOT EXISTS calc_perf BOOLEAN NOT NULL DEFAULT TRUE;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_base_task_type'
    ) THEN
        ALTER TABLE base_task
            ADD CONSTRAINT ck_base_task_type CHECK (task_type IN ('LEGACY', 'OPERATING'));
    END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uk_base_task_legacy_combo
    ON base_task (project_id, base_id, COALESCE(data_type, ''), COALESCE(unit, ''), COALESCE(stage, ''))
    WHERE deleted = FALSE AND task_type = 'LEGACY';

CREATE INDEX IF NOT EXISTS idx_base_task_type_base
    ON base_task (task_type, base_id) WHERE deleted = FALSE;

CREATE INDEX IF NOT EXISTS idx_base_task_pricing_detail
    ON base_task (pricing_detail_id) WHERE deleted = FALSE AND pricing_detail_id IS NOT NULL;

COMMENT ON COLUMN base_task.task_type IS '任务类型: LEGACY 老基地任务 / OPERATING 基地经营任务';
COMMENT ON COLUMN base_task.pricing_detail_id IS '关联项目执行计价明细 id (prj_pricing.id, supplier_id IS NULL)';
COMMENT ON COLUMN base_task.calc_perf IS '是否计算个人项目绩效 (TRUE=计算绩效 / FALSE=不计绩效; 均可供内部结算参考)';
COMMENT ON INDEX uk_base_task_legacy_combo IS '老任务唯一键: 仅约束 task_type=LEGACY; OPERATING 允许同项目×基地×执行计价明细建多条任务';

-- ---------- 2. 基地经营任务月度量结版本表 ----------
CREATE TABLE IF NOT EXISTS base_op_task_settle (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by    BIGINT,
    created_at    TIMESTAMP,
    updated_by    BIGINT,
    updated_at    TIMESTAMP,
    deleted       BOOLEAN        NOT NULL DEFAULT FALSE,
    task_id       BIGINT         NOT NULL,
    ym            VARCHAR(7)     NOT NULL,
    version_no    INTEGER        NOT NULL,
    status        VARCHAR(20)    NOT NULL,
    total_qty     NUMERIC(14, 2) NOT NULL DEFAULT 0,
    settled_by    BIGINT,
    settled_name  VARCHAR(50)    NOT NULL,
    settled_at    TIMESTAMP      NOT NULL,
    unlocked_by   BIGINT,
    unlocked_name VARCHAR(50),
    unlocked_at   TIMESTAMP,
    unlock_reason VARCHAR(500),
    CONSTRAINT ck_base_op_task_settle_ym CHECK (ym ~ '^\d{4}-\d{2}$'),
    CONSTRAINT ck_base_op_task_settle_ver CHECK (version_no >= 1),
    CONSTRAINT ck_base_op_task_settle_status CHECK (status IN ('ACTIVE', 'UNLOCKED'))
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_base_op_task_settle_ver
    ON base_op_task_settle (task_id, ym, version_no) WHERE deleted = FALSE;
CREATE UNIQUE INDEX IF NOT EXISTS uk_base_op_task_settle_active
    ON base_op_task_settle (task_id, ym) WHERE deleted = FALSE AND status = 'ACTIVE';
CREATE INDEX IF NOT EXISTS idx_base_op_task_settle_task_ym
    ON base_op_task_settle (task_id, ym, version_no DESC) WHERE deleted = FALSE;

COMMENT ON TABLE base_op_task_settle IS '基地经营任务按月独立量结版本表: 支持随时解锁与重结追加新版本，历次版本永久保留';

-- ---------- 3. 基地经营任务月度量结逐人逐日原始产量快照表 ----------
CREATE TABLE IF NOT EXISTS base_op_task_settle_daily (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by  BIGINT,
    created_at  TIMESTAMP,
    updated_by  BIGINT,
    updated_at  TIMESTAMP,
    deleted     BOOLEAN        NOT NULL DEFAULT FALSE,
    settle_id   BIGINT         NOT NULL,
    task_id     BIGINT         NOT NULL,
    ym          VARCHAR(7)     NOT NULL,
    emp_id      BIGINT         NOT NULL,
    emp_name    VARCHAR(50)    NOT NULL,
    report_date DATE           NOT NULL,
    qty         NUMERIC(14, 2) NOT NULL,
    CONSTRAINT ck_base_op_task_settle_daily_ym CHECK (ym ~ '^\d{4}-\d{2}$')
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_base_op_task_settle_daily
    ON base_op_task_settle_daily (settle_id, emp_id, report_date) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_base_op_task_settle_daily_task_ym
    ON base_op_task_settle_daily (task_id, ym, settle_id) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_base_op_task_settle_daily_emp
    ON base_op_task_settle_daily (emp_id, report_date) WHERE deleted = FALSE;

COMMENT ON TABLE base_op_task_settle_daily IS '基地经营任务量结逐人逐日原始产量快照 (供基地薪酬按日/按月计算项目绩效及历史追溯)';
