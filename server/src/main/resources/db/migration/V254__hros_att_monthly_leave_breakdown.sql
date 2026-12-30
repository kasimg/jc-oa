-- =====================================================================
-- V254__hros_att_monthly_leave_breakdown.sql — 考勤月报增强刀 A 「全假种聚合」列落地
--   依据 docs/任务计划-考勤月报增强-2026-11-13.md §3.3(数据形状) 与 §二「全假种 tip」。
--
--   单列 jsonb leave_breakdown: [{type, minutes, days}] —— 逐假种聚合 (12 假种穷举, 未出现假种不出键;
--   days 走半天 0.5/整天 1 口径, 与 leave_days 同源)。不扩 V199 固定列族: 列族膨胀且年假等不进算薪,
--   年假只进本列供 tip 展示, 不进算薪契约列。
--   存量行 DEFAULT '[]' 无需回填 (下次重算即覆盖); 聚合单源 AttendanceMonthlyAggSupport。
-- =====================================================================

ALTER TABLE hros_att_monthly
    ADD COLUMN leave_breakdown JSONB NOT NULL DEFAULT '[]'::jsonb;

COMMENT ON COLUMN hros_att_monthly.leave_breakdown IS
    '全假种聚合 [{type,minutes,days}] (未出现假种不出键; 年假只进本列不进算薪契约列)';
