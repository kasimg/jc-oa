-- =====================================================================
-- V220__hros_att_shift_work_rest.sql — 班次模型精简 (企微式「上班区间 + 午休」):
--   公司固定打卡只有「上下午 + 午休」一种模式, 多段上下班 (至多三段) 与半天锚
--   (am_end/pm_start, 空兜休息段/首段/对半) 是没人用的复杂度, 且是半天折算歧义
--   温床 (选「上午」经兜底折出别的段)。收成两区间:
--     work_start/work_end 上班区间 (原 start_1/end_1 改名)
--     rest_start/rest_end 午休区间 —— 工作班必配 (DB CHECK 钉, 不再可空)
--   上下午纯派生无兜底: 上午 = work_start→rest_start, 下午 = rest_end→work_end;
--   折算单源 common.base.OaShiftMinutesUtils (考勤/审批两份副本随刀收敛)。
-- =====================================================================

-- ① 存量改写 (所有行, 含已删, 满足新 CHECK): 多段行包络成单区间 —— 下班取末段止
--    (end_1 ← end_3/end_2), 午休缺省从首段间空档补, 二/三段列同句清空 (V144 旧 CHECK
--    「二段起 ≥ 一段止」逐行即时校验, 不清则包络当场被拒); PG 的 SET 右值一律取旧行值。
--    固定班2 形态: 段一 09:00-12:00 + 段二 13:30-18:00 → 上班 09:00-18:00 + 午休 12:00-13:30;
--    三段行取首空档 (公司模式无此形态, 仅为迁移完备, 次空档并入上班时长)。
UPDATE hros_att_shift
   SET end_1      = COALESCE(end_3, end_2),
       rest_start = COALESCE(rest_start, end_1),
       rest_end   = COALESCE(rest_end, start_2),
       start_2    = NULL,
       end_2      = NULL,
       start_3    = NULL,
       end_3      = NULL
 WHERE start_2 IS NOT NULL;

-- ② 仍缺午休的工作班 (单段无空档): 按区间中点对半 —— 与旧「单段对半」兜底同值;
--    休息班 (shift_type=2) 全占位时刻不补 (CHECK 按类型豁免)。
UPDATE hros_att_shift
   SET rest_start = start_1 + (end_1 - start_1) / 2,
       rest_end   = start_1 + (end_1 - start_1) / 2
 WHERE shift_type = 1
   AND rest_start IS NULL;

-- ③ 改名 + 收列: start_1/end_1 → work_start/work_end (随列名走的 CHECK 一并延续);
--    多段列与半天锚退役 (其上的旧 CHECK 随 DROP COLUMN 自动摘除)。
ALTER TABLE hros_att_shift RENAME COLUMN start_1 TO work_start;
ALTER TABLE hros_att_shift RENAME COLUMN end_1 TO work_end;
ALTER TABLE hros_att_shift
    DROP COLUMN start_2,
    DROP COLUMN end_2,
    DROP COLUMN start_3,
    DROP COLUMN end_3,
    DROP COLUMN am_end,
    DROP COLUMN pm_start;

-- ③b 工作班工时按新模型重算 (上班区间 − 午休; 与写侧 AttendanceStageUtils.workHours 同式),
--     包络后的多段行工时随形态变更, 单段行重算值不变; 审批折算读口 work_hours 不再与时段脱节。
UPDATE hros_att_shift
   SET work_hours = ROUND((EXTRACT(EPOCH FROM (work_end - work_start))
                         - EXTRACT(EPOCH FROM (rest_end - rest_start))) / 3600.0, 1)
 WHERE shift_type = 1;

-- ④ 新闸: 工作班午休必配且整体落在上班区间内 (原「落一段内」仅写侧闸, 升 DB 钉;
--    休息班全列占位/空午休豁免)。止>起沿用 V144 既有 CHECK (随改名延续)。
ALTER TABLE hros_att_shift
    ADD CONSTRAINT ck_att_shift_rest_in_work CHECK (
        shift_type = 2
        OR (rest_start IS NOT NULL AND rest_end IS NOT NULL
            AND rest_start >= work_start AND rest_end <= work_end));

COMMENT ON TABLE hros_att_shift IS
    '班次库 (企微式上班区间+午休, 上下午纯派生; 可打卡时段/宽限/工时; 软删)';
