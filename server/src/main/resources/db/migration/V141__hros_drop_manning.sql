-- 编制业务整体下线 (2026-10-23 定稿): 单值编制 + 部门×职级编制 + 部门×岗位编制三段全部移除。
-- 旧迁移 V100/V101/V125/V126/V131/V133 一律不改; 本刀只删列与表。
ALTER TABLE hros_position DROP CONSTRAINT IF EXISTS ck_hros_position_manning;
ALTER TABLE hros_position DROP COLUMN IF EXISTS manning;
ALTER TABLE hros_position DROP COLUMN IF EXISTS is_limit_manning;

ALTER TABLE hros_department DROP CONSTRAINT IF EXISTS ck_hros_department_manning;
ALTER TABLE hros_department DROP COLUMN IF EXISTS manning;

DROP TABLE IF EXISTS hros_department_job_title_manning;
DROP TABLE IF EXISTS hros_department_headcount;
