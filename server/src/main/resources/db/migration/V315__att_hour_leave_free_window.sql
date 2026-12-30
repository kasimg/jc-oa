-- =====================================================================
-- V315__att_hour_leave_free_window.sql — 小时假免卡时段 (2026-11-30 刀):
--   小时假 (事假小时制单 ext.hours + startTime/endTime, 半日档空) 不再整天免卡:
--   只免假窗口那一段, 窗外照常按卡判 (锚平移: 假窗覆盖班起迟到锚=假止 /
--   覆盖班止早退锚=假起), 计实出勤 1 天, leave_days 按折天计 (修整天超扣)。
--   判定单源 AttendanceLeaveUtils.freeOf + AttendanceStageUtils.evaluate;
--   存量行不回填, 下次重算自然长出 (已确认/封账月不翻案; 无时刻旧单走回落不翻)。
-- =====================================================================

-- ① 免卡段值域 +5 (小时假窗口; 单源 AttendanceConstants.LEAVE_FREE_TIME)
ALTER TABLE hros_att_daily DROP CONSTRAINT ck_att_daily_free_slot;
ALTER TABLE hros_att_daily
    ADD CONSTRAINT ck_att_daily_free_slot
        CHECK (leave_free_slot IS NULL OR leave_free_slot BETWEEN 1 AND 5);
COMMENT ON COLUMN hros_att_daily.leave_free_slot
    IS '请假免卡段 (V222/V315): 1无假 2整天免卡 3免上午 4免下午 5小时假窗口〔窗外按卡判锚平移〕; NULL=V222 前旧行未重算';

-- ② 冲抵粒度值域 +3 (小时假; 单源 AttendanceConstants.DAILY_PORTION_HOUR)
ALTER TABLE hros_att_daily DROP CONSTRAINT hros_att_daily_leave_portion_check;
ALTER TABLE hros_att_daily
    ADD CONSTRAINT hros_att_daily_leave_portion_check CHECK (leave_portion IN (1, 2, 3));
COMMENT ON COLUMN hros_att_daily.leave_portion IS '请假冲抵粒度 (1=整天/2=半天/3=小时假〔V315, 月报按折天计 leave_days〕)';

-- ③ 月报请假天数精度加宽 (小时假折天三位小数; 对齐 personal/sick_leave_days NUMERIC(6,3), 存量 1/0.5 无损)
ALTER TABLE hros_att_monthly
    ALTER COLUMN leave_days TYPE NUMERIC(6, 3) USING leave_days::numeric;
COMMENT ON COLUMN hros_att_monthly.leave_days IS '请假天数 (整天=1/半天=0.5/小时假=折天 min÷班次全天 min 三位小数〔V315〕; 由日结按 leave_portion 聚合)';