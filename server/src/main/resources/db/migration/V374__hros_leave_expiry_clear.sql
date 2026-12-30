-- =====================================================================
-- V349__hros_leave_expiry_clear.sql — 额度种假期到期自动清零 (2026-12-25 拍板)
--   ① change_type 扩 9 = 到期清零 (非清零分界, 保留历史授予/已用; 词面「到期清零」);
--   ② 定时任务 leave-expiry-clear: 每日 00:10 扫已到期额度桶清零
--      (年假按自然年, 非年假方案按 endDate 次日; API 启动补跑漏跑日期)。
-- =====================================================================

ALTER TABLE hros_leave_balance_log DROP CONSTRAINT hros_leave_balance_log_change_type_check;
ALTER TABLE hros_leave_balance_log
    ADD CONSTRAINT hros_leave_balance_log_change_type_check CHECK (change_type IN (1, 2, 3, 4, 5, 6, 7, 8, 9));
COMMENT ON TABLE hros_leave_balance_log IS
    '假期余额变动流水 (append-only; change_type 1发放/2扣减/3调整/4清零/5加班转入/6销假回滚/7封账清零/8授予覆写/9到期清零; 调休按 minutes, 其余按 days)';

INSERT INTO sys_job (job_key, name, description, cron, params)
VALUES ('leave-expiry-clear', '额度种假期到期清零',
        '每日 00:10 清零已到期额度种假期剩余额度（年假按自然年，非年假按方案结束日期）',
        '0 10 0 * * *', '{}'::jsonb);