-- =====================================================================
-- V493__base_portal_implicit_att_group_and_schedule.sql — 基地门户 06 号工单
--   1. 新增基地极简排班表 base_portal_schedule
--      （执行人 × 自然日班次，强制 (zone=2, base_id) 隔离，支持一键铺排与单格调班）
--   2. 新增基地出勤时间月报改判留痕表 base_portal_att_monthly_override
--      （仅记录出勤状态 att_status、月报核定工时 approved_hours、必填改判原因 override_reason
--       与操作人 operator_id，绝不反写 base_portal_daily_entry 任务工时与产量/绩效）
-- =====================================================================

-- ---------- A. 基地极简排班表 ----------
CREATE TABLE IF NOT EXISTS base_portal_schedule (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by     BIGINT,
    created_at     TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by     BIGINT,
    updated_at     TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted        BOOLEAN        NOT NULL DEFAULT FALSE,
    zone           INTEGER        NOT NULL DEFAULT 2,
    base_id        BIGINT         NOT NULL,
    user_id        BIGINT         NOT NULL,
    schedule_date  DATE           NOT NULL,
    shift_code     VARCHAR(16)    NOT NULL DEFAULT 'day',
    planned_hours  NUMERIC(5, 2)  NOT NULL DEFAULT 8 CHECK (planned_hours >= 0 AND planned_hours <= 24)
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_bp_schedule_unique
    ON base_portal_schedule (zone, base_id, user_id, schedule_date)
    WHERE deleted = FALSE;

CREATE INDEX IF NOT EXISTS idx_bp_schedule_base_date
    ON base_portal_schedule (zone, base_id, schedule_date)
    WHERE deleted = FALSE;

COMMENT ON TABLE base_portal_schedule IS '基地门户极简排班表（收口原多页排班为 执行人 × 当月天数 单一公共网格）';
COMMENT ON COLUMN base_portal_schedule.zone IS '隔离区编码（固定 2 = 基地经营）';
COMMENT ON COLUMN base_portal_schedule.shift_code IS '班次编码: day(白班) / early(早班) / late(晚班) / rest(放休)';
COMMENT ON COLUMN base_portal_schedule.planned_hours IS '当日排班应出勤工时（小时）';

-- ---------- B. 出勤时间月报改判留痕表（绝不反写任务工时与产量/绩效） ----------
CREATE TABLE IF NOT EXISTS base_portal_att_monthly_override (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by       BIGINT,
    created_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by       BIGINT,
    updated_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted          BOOLEAN        NOT NULL DEFAULT FALSE,
    zone             INTEGER        NOT NULL DEFAULT 2,
    base_id          BIGINT         NOT NULL,
    user_id          BIGINT         NOT NULL,
    entry_date       DATE           NOT NULL,
    att_status       VARCHAR(24)    NOT NULL,
    approved_hours   NUMERIC(5, 2)  NOT NULL DEFAULT 0 CHECK (approved_hours >= 0 AND approved_hours <= 24),
    override_reason  VARCHAR(500)   NOT NULL,
    operator_id      BIGINT         NOT NULL,
    operator_name    VARCHAR(100)
);

CREATE INDEX IF NOT EXISTS idx_bp_att_override_base_date
    ON base_portal_att_monthly_override (zone, base_id, user_id, entry_date)
    WHERE deleted = FALSE;

COMMENT ON TABLE base_portal_att_monthly_override IS '基地门户出勤时间月报单格改判留痕表（仅影响出勤状态与核定工时，绝不反写任务工时与产量/绩效）';
COMMENT ON COLUMN base_portal_att_monthly_override.att_status IS '6 色出勤状态: normal / late / miss / leave / absent / rest';
COMMENT ON COLUMN base_portal_att_monthly_override.approved_hours IS '月报核定出勤工时（0~24h，0.5h 步长）';
COMMENT ON COLUMN base_portal_att_monthly_override.override_reason IS '改判原因（必填留痕）';
COMMENT ON COLUMN base_portal_att_monthly_override.operator_id IS '改判操作人 sys_user.id';
