-- =====================================================================
-- V138__hros_personnel_entry_layer.sql — hros 复刻「入职入口层」
--   待入职池复用 hros_employee 主档: work_status=-1 待入职 / -2 放弃入职 (V138 起)。
--   放弃入职只补放弃时间一列; 入职登记表字段为只读配置, 不建表 (代码常量单源)。
-- =====================================================================

ALTER TABLE hros_employee ADD COLUMN give_up_dt TIMESTAMPTZ;
COMMENT ON COLUMN hros_employee.give_up_dt IS '放弃入职时间 (work_status=-2 时非空; 待入职池放弃动线留痕)';

-- 状态值域扩档: -2 放弃入职 (只出现在待入职池, 不进花名册流转)
ALTER TABLE hros_employee DROP CONSTRAINT hros_employee_work_status_check;
ALTER TABLE hros_employee ADD CONSTRAINT hros_employee_work_status_check
    CHECK (work_status IN (-2, -1, 1, 2, 3, 4));

CREATE INDEX idx_hros_employee_work_status ON hros_employee (work_status) WHERE deleted = FALSE;
