-- =====================================================================
-- V491__base_portal_web_punch_and_daily_entry.sql — 基地门户 03 号工单
--   1. 覆盖 V263 限制，对基地门户放开 Web 端打卡权限点 attendance.punch.self
--      （双轨同步：sys_role_menu + sys_field_data 载体 points，排除 supplier 与 admin；
--       严格幂等：ON CONFLICT DO NOTHING 与 NOT @> 守卫）。
--   2. 新增基地门户每日分任务工时与产量统一录入表 base_portal_daily_entry
--      （强制 (zone=2, base_id) 隔离、0.5h 步长与单日 ≤24h 业务校验在 Service 层强制执行，
--       表级 CHECK 保障非负与单条工时上限 24h，保留精确到秒打卡时间戳与审批/驳回字段）。
-- =====================================================================

-- ---------- A. 覆盖 V263 限制：放开 Web 打卡权限点 attendance.punch.self ----------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('business', 'pm', 'finance', 'pdirector', 'bdirector', 'gm',
                      'employee', 'staff', 'hr', 'pa', 'odirector', 'approval_staff')
   AND r.deleted = FALSE
   AND m.perms = 'attendance.punch.self'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["attendance.punch.self"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id IN (SELECT id FROM sys_role
                   WHERE role_key IN ('business', 'pm', 'finance', 'pdirector', 'bdirector', 'gm',
                                      'employee', 'staff', 'hr', 'pa', 'odirector', 'approval_staff')
                     AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["attendance.punch.self"]'::jsonb;

-- ---------- B. 每日分任务工时与产量统一录入表 ----------
CREATE TABLE IF NOT EXISTS base_portal_daily_entry (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by        BIGINT,
    created_at        TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by        BIGINT,
    updated_at        TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted           BOOLEAN        NOT NULL DEFAULT FALSE,
    zone              INTEGER        NOT NULL DEFAULT 2,
    base_id           BIGINT         NOT NULL,
    user_id           BIGINT         NOT NULL,
    entry_date        DATE           NOT NULL,
    task_id           BIGINT         NOT NULL DEFAULT 0,
    hours             NUMERIC(5, 2)  NOT NULL DEFAULT 0 CHECK (hours >= 0 AND hours <= 24),
    yield_qty         NUMERIC(18, 4)          CHECK (yield_qty IS NULL OR yield_qty >= 0),
    clock_in_at       TIMESTAMP,
    clock_out_at      TIMESTAMP,
    attendance_status VARCHAR(24)    NOT NULL DEFAULT 'normal',
    approval_status   VARCHAR(24)    NOT NULL DEFAULT 'draft',
    reject_reason     VARCHAR(500),
    source            VARCHAR(24)    NOT NULL DEFAULT 'batch'
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_bp_daily_entry_unique
    ON base_portal_daily_entry (zone, base_id, user_id, entry_date, task_id)
    WHERE deleted = FALSE;

CREATE INDEX IF NOT EXISTS idx_bp_daily_entry_base_user_date
    ON base_portal_daily_entry (zone, base_id, user_id, entry_date)
    WHERE deleted = FALSE;

CREATE INDEX IF NOT EXISTS idx_bp_daily_entry_base_task
    ON base_portal_daily_entry (zone, base_id, task_id)
    WHERE deleted = FALSE;

COMMENT ON TABLE base_portal_daily_entry IS '基地门户每日分任务工时与产量统一录入表（打卡、工时、产量同源闭环）';
COMMENT ON COLUMN base_portal_daily_entry.zone IS '隔离区编码（固定 2 = 基地经营）';
COMMENT ON COLUMN base_portal_daily_entry.task_id IS '关联基地任务ID（0 表示当日纯打卡锚点行）';
COMMENT ON COLUMN base_portal_daily_entry.hours IS '当日分任务出勤工时（0.5h 步长，单日总和 <= 24h）';
COMMENT ON COLUMN base_portal_daily_entry.yield_qty IS '当日分任务产量（选填，非负）';
COMMENT ON COLUMN base_portal_daily_entry.attendance_status IS '6 色出勤状态: normal / late / miss / leave / absent / rest';
COMMENT ON COLUMN base_portal_daily_entry.approval_status IS '审批状态: draft / pending / approved / rejected';
COMMENT ON COLUMN base_portal_daily_entry.source IS '录入入口: batch / calendar / clock_out / detail / web_punch';
