-- =====================================================================
-- V287__report_settle.sql — 日报结算 (工作汇报月度结算) 表 + 两枚配置
--   让号: 原 V286/V287/V288 → V287/V288/V289 (main 已占 V286 团队分类回补; 内容未变)。
--   依据 docs/任务计划-日报扣款与日报结算-2026-11-30.md 与方案档
--   《日报扣款与日报结算 v2》D13–D19、D22–D23、D29。
--   * report_settle_month: 一期 = 一个计薪月份 (自然月); status 0 未确认 / 1 已确认;
--     确认后结果冻结, 取消确认回到 0。
--   * report_settle_row: 一人一行 (重算覆盖系统次数, 人事调整次数 adj_* 不冲);
--     late_dates = [{date,time}] (迟交带首交时刻, 供 tip), miss_dates = [{date}]。
--   * report_settle_adjust_log: 每次微调 append-only 留痕 (谁/何时/加减几次/原因)。
--   * 配置两枚: report.period_start 09:30 → 17:50 (D23);
--     report.settle_start_month = 2026-12 (上线后第一个完整月份起算, D14;
--     部署时点需改期只改此值)。
-- =====================================================================

-- ---------- 1. 月结算头 ----------
CREATE TABLE report_settle_month (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    stat_year  INTEGER NOT NULL,
    stat_month INTEGER NOT NULL,                       -- 1~12
    status     INTEGER NOT NULL DEFAULT 0,             -- 0 未确认 / 1 已确认
    recalc_at  TIMESTAMPTZ,
    recalc_by  BIGINT,
    confirm_at TIMESTAMPTZ,
    confirm_by BIGINT,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_report_settle_month_ym CHECK (stat_month BETWEEN 1 AND 12),
    CONSTRAINT ck_report_settle_month_status CHECK (status IN (0, 1))
);
CREATE UNIQUE INDEX uk_report_settle_month ON report_settle_month (stat_year, stat_month)
    WHERE deleted = FALSE;
COMMENT ON TABLE report_settle_month IS '日报结算月 (一期=一个计薪月份; 0 未确认/1 已确认)';

-- ---------- 2. 人月行 ----------
CREATE TABLE report_settle_row (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    settle_id         BIGINT NOT NULL,                 -- report_settle_month.id
    employee_id       BIGINT NOT NULL,                 -- hros_employee.id
    employee_name     VARCHAR(64) NOT NULL,            -- 姓名快照 (列表零 join)
    should_days       INTEGER NOT NULL DEFAULT 0,      -- 应交天数
    on_time_days      INTEGER NOT NULL DEFAULT 0,      -- 按时
    late_count        INTEGER NOT NULL DEFAULT 0,      -- 系统迟交次数
    miss_count        INTEGER NOT NULL DEFAULT 0,      -- 系统漏交次数
    pending_count     INTEGER NOT NULL DEFAULT 0,      -- 未到截止
    unscheduled_count INTEGER NOT NULL DEFAULT 0,      -- 待排班
    adj_late          INTEGER NOT NULL DEFAULT 0,      -- 人事调整迟到次数 (可负)
    adj_miss          INTEGER NOT NULL DEFAULT 0,      -- 人事调整漏交次数 (可负)
    late_amount       NUMERIC(14, 2) NOT NULL DEFAULT 0,
    miss_amount       NUMERIC(14, 2) NOT NULL DEFAULT 0,
    total_amount      NUMERIC(14, 2) NOT NULL DEFAULT 0,
    late_dates        JSONB NOT NULL DEFAULT '[]'::jsonb,  -- [{date,time}]
    miss_dates        JSONB NOT NULL DEFAULT '[]'::jsonb,  -- [{date,time}]
    pending_dates     JSONB NOT NULL DEFAULT '[]'::jsonb,  -- 未到截止 [{date,time}]
    unscheduled_dates JSONB NOT NULL DEFAULT '[]'::jsonb,  -- 待排班 [{date,time}]
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_report_settle_row ON report_settle_row (settle_id, employee_id)
    WHERE deleted = FALSE;
COMMENT ON TABLE report_settle_row IS '日报结算人月行 (系统次数重算覆盖, 人事调整次数不冲)';

-- ---------- 3. 微调留痕 (append-only) ----------
CREATE TABLE report_settle_adjust_log (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    settle_id   BIGINT NOT NULL,
    row_id      BIGINT NOT NULL,                       -- report_settle_row.id
    employee_id BIGINT NOT NULL,
    late_delta  INTEGER NOT NULL DEFAULT 0,            -- 迟交加减几次
    miss_delta  INTEGER NOT NULL DEFAULT 0,            -- 漏交加减几次
    reason      VARCHAR(500) NOT NULL,                 -- 原因必填
    created_by  BIGINT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_report_settle_adjust_log_row ON report_settle_adjust_log (row_id);
COMMENT ON TABLE report_settle_adjust_log IS '日报结算人事微调留痕 (append-only; 禁 UPDATE/DELETE)';

-- ---------- 4. 配置: 周期起点 17:50 (D23) + 起算月 (D14) ----------
UPDATE sys_config
   SET config_value = '17:50', updated_at = now()
 WHERE config_key = 'report.period_start';

INSERT INTO sys_config (config_name, config_key, config_value, is_system)
SELECT '日报结算起算月', 'report.settle_start_month', '2026-12', TRUE
 WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'report.settle_start_month');