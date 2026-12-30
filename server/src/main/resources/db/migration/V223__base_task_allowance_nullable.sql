-- =====================================================================
-- V223__base_task_allowance_nullable.sql — 绩效日额下发放开 (2026-11-07 拍板)
--   下发任务不再定绩效: daily_allowance NULL = 未定绩效, 计算按 0
--   (BasePlanSupport.PlanParams nvl 兜底); 由任务负责人在方案变更
--   POST /api/base/task/plan 中配置, 变更落 base_task_plan_log 版本快照。
-- =====================================================================
ALTER TABLE base_task ALTER COLUMN daily_allowance DROP NOT NULL;
COMMENT ON COLUMN base_task.daily_allowance IS '固定绩效日额 (任务内全员统一; NULL = 未定绩效, 计算按 0)';
