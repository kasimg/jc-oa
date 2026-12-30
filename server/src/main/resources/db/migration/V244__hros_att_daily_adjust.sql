-- =====================================================================
-- V244 考勤日级调整层 (刀 E, 设计定案 21/22): hros_att_daily_adjust
--   append-only 独立事实行 (emp×日期×调整值), 最新一条生效; 撤销 = 追加新行。
--   五面解耦: 不 update 不外键台账 (无 FK/无 should_days/无月报概念),
--   台账行 (hros_att_daily) 永远由日结重算引擎产出, adjust 恒最高优先输入。
--   值域 (AttendanceAdjustValueEnum): 1出差/2公出/3免计正常/4缺勤;
--   请假类永不进值域 (涉假期余额一律走审批流程, 红线)。
--   source: 1矩阵手改 (manual) / 2审批回写 (approval) —— 两源同闸同留痕。
-- =====================================================================

CREATE TABLE hros_att_daily_adjust (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id    BIGINT      NOT NULL, -- hros_employee (无台账外键, 五面解耦①)
    work_date      DATE        NOT NULL,
    adjust_value   SMALLINT    NOT NULL CHECK (adjust_value IN (1, 2, 3, 4)),
                   -- 1出差/2公出/3免计正常/4缺勤 (AttendanceAdjustValueEnum; 请假类不进值域)
    derived_status SMALLINT,             -- 落行时的原派生值快照 (hros_att_daily.status; NULL = 当日无日结行)
    reason         VARCHAR(200) NOT NULL, -- 理由必填 (四闸之一; 审批回写 = 单据事由)
    source         SMALLINT    NOT NULL DEFAULT 1 CHECK (source IN (1, 2)),
                   -- 1矩阵手改 / 2审批回写
    created_by     BIGINT,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_hros_att_daily_adjust_emp_date ON hros_att_daily_adjust (employee_id, work_date);
COMMENT ON TABLE hros_att_daily_adjust IS '考勤日级调整事实行 (append-only 最新一条生效; 日结重算最高优先输入; 封账/已确认月拒改)';
