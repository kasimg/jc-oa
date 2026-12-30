-- =====================================================================
-- V337__hros_employee_age_manual.sql — 员工工龄/司龄手改覆盖列
--
--   人事详情「基本信息」卡新增 工龄/司龄 两字段：读侧按来源现算（司龄 = hire_date；
--   工龄 = 工作经历最早 start_date，无经历回退 first_work_date），仅人事
--   （personnel.employee.edit）可手改。手改值非空时覆盖自动推算并冻结，清空恢复自动。
--   口径：两列可空；NULL/空 = 未手改；不新增权限点，不动既有六块接口与算薪。
-- =====================================================================

ALTER TABLE hros_employee
    ADD COLUMN work_age_manual    VARCHAR(50),
    ADD COLUMN service_age_manual VARCHAR(50);

COMMENT ON COLUMN hros_employee.work_age_manual IS '司龄手改值 (非空覆盖自动推算并冻结; NULL = 自动)';
COMMENT ON COLUMN hros_employee.service_age_manual IS '工龄手改值 (非空覆盖自动推算并冻结; NULL = 自动)';