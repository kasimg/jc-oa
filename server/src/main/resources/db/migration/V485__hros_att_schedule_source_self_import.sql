-- =====================================================================
-- V476__hros_att_schedule_source_self_import.sql — 排班改造刀:
--   排班来源扩展: 4 = App 自助选班 / 5 = Excel 导入.
--   V148 来源枚举只含 1 手动排班 / 2 周期铺排 / 3 调换班; 本刀新增
--   排班制空日 App 自选班次 (4) 与排班页 Excel 矩阵导入 (5, 含清空格).
--   不改存量数据, 不改表结构其余列.
-- =====================================================================

ALTER TABLE hros_att_schedule DROP CONSTRAINT IF EXISTS hros_att_schedule_source_check;
ALTER TABLE hros_att_schedule
    ADD CONSTRAINT hros_att_schedule_source_check
        CHECK (source IN (1, 2, 3, 4, 5));

COMMENT ON COLUMN hros_att_schedule.source IS
    '排班来源: 1手动排班 / 2周期计划铺排 / 3调换班 / 4App自助选班 / 5Excel导入';
