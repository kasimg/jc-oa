-- =====================================================================
-- V348__hros_leave_schema_employee_alloc.sql — 非年假假期方案按员工分配
--   2026-12-24 拍板: 选非年假时隐藏年资档, 有效期模式增加 3=起止日期,
--   增加假期起止日期、按年度天数、员工多选; 保存写入员工假期余额与流水。
--   年假方案 (leave_type=5) 保持每假种唯一一条; 非年假允许多条并存 (按员工分配记录).
--   employee_ids JSONB 数组 [Long...]; year_days JSONB [{year, days}...].
-- =====================================================================

ALTER TABLE hros_leave_schema DROP CONSTRAINT IF EXISTS hros_leave_schema_expiry_mode_check;
ALTER TABLE hros_leave_schema
    ADD CONSTRAINT hros_leave_schema_expiry_mode_check CHECK (expiry_mode IN (1, 2, 3));
COMMENT ON COLUMN hros_leave_schema.expiry_mode IS
    '有效期模式: 1自然年 / 2入职日顺延 / 3起止日期 (非年假)';

ALTER TABLE hros_leave_schema ADD COLUMN start_date DATE;
ALTER TABLE hros_leave_schema ADD COLUMN end_date DATE;
ALTER TABLE hros_leave_schema ADD COLUMN employee_ids JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE hros_leave_schema ADD COLUMN year_days JSONB NOT NULL DEFAULT '[]'::jsonb;
COMMENT ON COLUMN hros_leave_schema.start_date IS '假期开始日期 (仅非年假起止日期模式)';
COMMENT ON COLUMN hros_leave_schema.end_date IS '假期结束日期 (仅非年假起止日期模式)';
COMMENT ON COLUMN hros_leave_schema.employee_ids IS '分配员工 id 清单 [Long...] (仅非年假方案)';
COMMENT ON COLUMN hros_leave_schema.year_days IS '按年度假期天数 [{year, days}...] (仅非年假方案)';

DROP INDEX IF EXISTS uk_hros_leave_schema_type;
-- 年假方案每假种仍只允许一条 (leave_type=5); 非年假同一假种允许多条并存
CREATE UNIQUE INDEX uk_hros_leave_schema_annual ON hros_leave_schema (leave_type)
    WHERE deleted = FALSE AND leave_type = 5;
CREATE INDEX idx_hros_leave_schema_type ON hros_leave_schema (leave_type) WHERE deleted = FALSE;

COMMENT ON TABLE hros_leave_schema IS
    '假期方案: 年假按年资档规则 (每假种一条) / 非年假按员工起止日期分配 (同假种多条)';