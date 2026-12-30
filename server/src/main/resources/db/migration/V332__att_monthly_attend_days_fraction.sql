-- =====================================================================
-- V332__att_monthly_attend_days_fraction.sql — 考勤月报实出勤改小数 — 2026-12-22
--   依据 docs/任务计划-考勤月报实出勤小数-2026-12-22.md §3.3:
--     * 应出勤 should_days 保持整数日历工作日数不变;
--     * 实出勤 attend_days INT → NUMERIC(6,3): 普通日 1 天; 半天假当天另半天 0.5 天;
--       小时假 = 1 − 请假折天 (三位小数); 全天假 0 天;
--     * 存量整数无损 (20 → 20.000); 历史月不批量回填, 只随重算生效。
-- =====================================================================

ALTER TABLE hros_att_monthly
    ALTER COLUMN attend_days TYPE NUMERIC(6,3) USING attend_days::NUMERIC(6,3),
    ALTER COLUMN attend_days SET DEFAULT 0;

COMMENT ON COLUMN hros_att_monthly.attend_days IS '实出勤天数 (普通日 1; 半天假另半天 0.5; 小时假 1−请假折天, 三位小数; 状态 1/2/3/4 计, 单侧缺卡计出勤)';