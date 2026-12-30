-- V218: 打卡模拟刀 —— 系统管理「打卡模拟」页签专用, source 扩 7 (AttendancePunchSourceEnum.SIMULATED)
-- (模拟打卡走 AttendanceSimulateWriteService: 闸链同管理端补录, 落流水后当日日结重算;
--  模拟卡可被 /simulate/cleanup 按 source=7 一键逻辑删 + 受影响区间重算;
--  权限点 attendance.simulate.edit 管理面 admin 恒通, 不播种 —— 同 SCHEDULE_EDIT_POINT 先例;
--  择期整刀删除: 见 docs/任务计划-打卡模拟-2026-11-05.md 删除预案)
ALTER TABLE hros_att_punch DROP CONSTRAINT hros_att_punch_source_check;
ALTER TABLE hros_att_punch
    ADD CONSTRAINT hros_att_punch_source_check CHECK (source IN (1, 2, 3, 4, 5, 6, 7));
    -- 1管理端补录 / 2门户自助 / 3地点打卡 / 4WiFi打卡 / 5补卡审批 / 6App人脸打卡 / 7模拟打卡

COMMENT ON COLUMN hros_att_punch.source
    IS '打卡来源: 1 管理端补录 / 2 门户自助 / 3 地点打卡 / 4 WiFi打卡 / 5 补卡审批 / 6 App人脸打卡 / 7 模拟';
