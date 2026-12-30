-- =====================================================================
-- V3__append_log_created_by.sql — 审计流水表补基类统一列 (scaffold-auth-login)
-- 原因: AppendOnlyEntity 统一含 created_by (§1.3), V1 的两张 append-only 表漏建该列。
-- sys_oper_log另有 oper_id 业务列, created_by 为基类统一字段 (两列并存, 语义见注释)。
-- =====================================================================

ALTER TABLE sys_login_log ADD COLUMN created_by BIGINT;
ALTER TABLE sys_oper_log ADD COLUMN created_by BIGINT;

COMMENT ON COLUMN sys_login_log.created_by IS '记录创建人 (基类统一字段; 流水主体以 username 记账)';
COMMENT ON COLUMN sys_oper_log.created_by IS '记录创建人 (基类统一字段; 业务操作人以 oper_id 记账)';
