-- V336__hros_entry_form_child_fields.sql — 2026-12-23 入职登记表回写员工子表补齐字段
-- 家庭成员补：出生年月 / 工作单位 / 任职职位；紧急联系人补：是否主要联系人
-- 对应入职登记表相对员工档案多出的字段，提交时随子表行一并落库并在员工详情展示。
ALTER TABLE hros_emp_family
    ADD COLUMN birthday_month VARCHAR(7),
    ADD COLUMN company        VARCHAR(100),
    ADD COLUMN job_title      VARCHAR(100);

COMMENT ON COLUMN hros_emp_family.birthday_month IS '成员出生年月 (yyyy-MM)';
COMMENT ON COLUMN hros_emp_family.company        IS '工作单位';
COMMENT ON COLUMN hros_emp_family.job_title      IS '任职职位';

ALTER TABLE hros_emp_emergency
    ADD COLUMN is_primary BOOLEAN;

COMMENT ON COLUMN hros_emp_emergency.is_primary IS '是否主要联系人';