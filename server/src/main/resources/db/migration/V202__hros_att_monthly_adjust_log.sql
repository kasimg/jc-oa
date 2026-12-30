-- =====================================================================
-- V202__hros_att_monthly_adjust_log.sql — 月报封账/改判留痕表 (工资考勤全链刀② G8/E3; 11-01 规则 E2)
--   hros_att_monthly_adjust_log: append-only (表名 *_log 进 check-standards 禁 UPDATE/DELETE 名单),
--   一行 = 一次管理动作: action 1=人事封账 / 2=财务审批通过落档 / 3=解封 / 4=人事改判 (改月报计数列)。
--   改判留痕 field/old_value/new_value 三列 (改判一次改一列一行; 封账/落档/解封 三列为空只记动作);
--   remark 必填人话理由 (改判/解封写侧闸 ATT-1086)。operator_user_id = 当前会话 sys_user。
--   员工只读月报 (E3 v8: 无确认审批动作), 员工自助确认 (V117) 保留兼容不入本表。
--   口径: 逻辑删表唯一位不适用 (流水无唯一位); 审计列全套照 hros_leave_balance_log 形态, 实体继承 BaseEntity。
-- =====================================================================

CREATE TABLE hros_att_monthly_adjust_log (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    monthly_id       BIGINT   NOT NULL,                 -- hros_att_monthly.id
    employee_id      BIGINT   NOT NULL,                 -- hros_employee (冗余, 按人查留痕免 join)
    stat_year        INT      NOT NULL,
    stat_month       SMALLINT NOT NULL,
    action           SMALLINT NOT NULL CHECK (action IN (1, 2, 3, 4)),  -- 1封账/2财务落档/3解封/4改判
    field            VARCHAR(40),                        -- 改判列名 (lateCount/earlyCount/missCardCount/absentDays/...; 非改判 null)
    old_value        VARCHAR(50),
    new_value        VARCHAR(50),
    remark           VARCHAR(200) NOT NULL,              -- 理由 (人话, 写侧闸非空)
    operator_user_id BIGINT,                            -- 操作人 sys_user id
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_att_monthly_adjust_log_monthly ON hros_att_monthly_adjust_log (monthly_id);
CREATE INDEX idx_hros_att_monthly_adjust_log_emp ON hros_att_monthly_adjust_log (employee_id, stat_year, stat_month);
COMMENT ON TABLE hros_att_monthly_adjust_log IS '月报封账/财务落档/解封/人事改判留痕 (append-only; action 1封账/2落档/3解封/4改判)';
