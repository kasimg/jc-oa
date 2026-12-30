-- F-D8 (2026-11-05 考勤发现修复刀): 余额 save/delete 落「授予覆写」留痕流水
-- (AttendanceConstants.BALANCE_SAVE_MARK = 8, days 恒 0 不参与派生) —— change_type
-- 值域随 V201 口径放宽到 8。词面见 AttendanceBalanceChangeEnum.SAVE_MARK「授予覆写」。
ALTER TABLE hros_leave_balance_log DROP CONSTRAINT hros_leave_balance_log_change_type_check;

ALTER TABLE hros_leave_balance_log
    ADD CONSTRAINT hros_leave_balance_log_change_type_check CHECK (change_type IN (1, 2, 3, 4, 5, 6, 7, 8));
