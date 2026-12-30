-- =====================================================================
-- V201__hros_leave_balance_minutes.sql — 调休余额改分钟流水 (工资考勤全链刀② B4/C2/C4)
--   hros_leave_balance_log.minutes: 带符号分钟变动量 (加班转入 +, 请调休假扣减 −, 封账清零 −剩余)。
--   口径 (总计划 §3 B4): 调休假 (code 6) 余额 = Σ minutes (流水派生, 无年度授予形态);
--   年假等法定种继续走 days 列 + hros_leave_balance 年度授予。两套单位互斥: 调休流水 days 恒 0,
--   天制流水 minutes 恒 0 —— 读侧按假种二分 (AttendanceLeaveBalanceQueryService)。
--   change_type 扩 7 = 封账清零 (与手动清零 4 分码, 月报封账 C4 专用; 重封账不重复 — 以
--   hros_att_monthly.pay_settled_at 幂等标记为准, 不读本表判重)。
--   append-only 纪律不变 (表名 *_log, check-standards 拦 UPDATE/DELETE)。
-- =====================================================================

ALTER TABLE hros_leave_balance_log
    ADD COLUMN minutes INT NOT NULL DEFAULT 0;
COMMENT ON COLUMN hros_leave_balance_log.minutes IS '带符号分钟变动量 (调休假专用: 加班转入 +/扣减 −/封账清零 −; 天制假种恒 0)';

ALTER TABLE hros_leave_balance_log DROP CONSTRAINT hros_leave_balance_log_change_type_check;
ALTER TABLE hros_leave_balance_log
    ADD CONSTRAINT hros_leave_balance_log_change_type_check CHECK (change_type IN (1, 2, 3, 4, 5, 6, 7));
COMMENT ON TABLE hros_leave_balance_log IS '假期余额变动流水 (append-only; change_type 1发放/2扣减/3调整/4清零/5加班转入/6销假回滚/7封账清零; 调休按 minutes, 其余按 days)';
