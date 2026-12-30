-- =====================================================================
-- V207__hros_leave_quota_supply.sql — 假期配额补给刀①: 年假自动配给侧写
--   ① 年假假期方案种子: auto_grant=true + 法定年资档 ([1,10)→5 / [10,20)→10 / [20+]→15,
--      自然年模式; 对既有库幂等 (partial unique 推断 ON CONFLICT)。
--      首配特例 (上年报到 7/1 前后 5/3 天) 与病假超档判定在执行侧
--      AttendanceLeaveAutoGrantRunner (政策强规则, 常量钉死, 不进档表)。
--   ② 事假最小申请单位 30→60 分钟 (政策: 事假最小单位 1h; V200 默认 30, 已自改过的库不动)。
-- =====================================================================

UPDATE hros_leave_type SET min_minutes = 60, updated_at = now()
 WHERE code = 1 AND deleted = FALSE AND min_minutes = 30;

INSERT INTO hros_leave_schema (leave_type, name, expiry_mode, auto_grant, seniority_tiers)
VALUES (5, '年假方案', 1, TRUE,
        '[{"minYears":1,"days":5},{"minYears":10,"days":10},{"minYears":20,"days":15}]'::jsonb)
ON CONFLICT (leave_type) WHERE deleted = FALSE DO NOTHING;
