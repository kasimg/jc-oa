-- =====================================================================
-- V222__att_daily_leave_free_slot.sql — 日结请假免卡段列 (考勤日报月度统一结算刀):
--   G3 落地「半天假另半天须打卡」: 半天假那天的免卡半边不再整日吞掉状态,
--   另半天按卡判 (有卡按卡 / 缺卡), 免卡段记列留痕供排查与重算幂等。
--   值域 (单源 AttendanceConstants.LEAVE_FREE_* / AttendanceLeaveUtils.freeSlotOf):
--     1 无假 / 非免卡 (非请假日)
--     2 整天免卡 (整天假与多日假中间日, 状态恒 6 请假, 迟到早退缺卡分钟清零)
--     3 免上午 (结束日上午止: 上午免卡, 下午须打上下班卡, 迟到锚 = 午休止)
--     4 免下午 (起始日下午起: 下午免卡〔离岗〕, 上午须打上下班卡, 离岗不判早退)
--   判定单源 AttendanceStageUtils.evaluate; 存量行不回填, 下次重算自然长出。
-- =====================================================================

ALTER TABLE hros_att_daily
    ADD COLUMN leave_free_slot SMALLINT NULL,
    ADD CONSTRAINT ck_att_daily_free_slot
        CHECK (leave_free_slot IS NULL OR leave_free_slot BETWEEN 1 AND 4);

COMMENT ON COLUMN hros_att_daily.leave_free_slot
    IS '请假免卡段 (V222): 1无假 2整天免卡 3免上午〔下午须打卡〕 4免下午〔上午须打卡〕; NULL=V222 前旧行未重算';
