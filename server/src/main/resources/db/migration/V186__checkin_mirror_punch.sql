-- V186: App 人脸打卡镜像口 —— checkin 域判定通过后同事务落打卡流水, source 扩 6
-- (AttendancePunchSourceEnum.APP_FACE; 镜像走 AttendancePunchWriteService.mirrorFromAppFace,
--  同刻重复幂等跳过同补卡回写, 不设可打卡时段闸 —— 企微口径: 时段外打卡照落, 由日结判定)
ALTER TABLE hros_att_punch DROP CONSTRAINT hros_att_punch_source_check;
ALTER TABLE hros_att_punch
    ADD CONSTRAINT hros_att_punch_source_check CHECK (source IN (1, 2, 3, 4, 5, 6));
    -- 1管理端补录 / 2门户自助 / 3地点打卡 / 4WiFi打卡 / 5补卡审批 / 6App人脸打卡

COMMENT ON COLUMN hros_att_punch.source
    IS '打卡来源: 1 管理端补录 / 2 门户自助 / 3 地点打卡 / 4 WiFi打卡 / 5 补卡审批 / 6 App人脸打卡';
