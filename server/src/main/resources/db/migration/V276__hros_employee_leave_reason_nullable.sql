-- =====================================================================
-- V276__hros_employee_leave_reason_nullable.sql — 离职原因类别可空 (刀⑤ D31)
--   * hros_employee_leave.leave_reason 原 NOT NULL (V102 §42-58)
--   * 本人发起的离职单不记类别, 文字走 leave_reason_desc (原因说明) —— D31/D36
--   * 人事代发被动离职照旧必填 (写侧校验, 不由列约束承担)
-- =====================================================================

alter table hros_employee_leave alter column leave_reason drop not null;

comment on column hros_employee_leave.leave_reason is
    '离职原因类别 (LeaveReasonEnum 1~26; 可空 = 本人发起未记类别, 原因说明见 leave_reason_desc)';