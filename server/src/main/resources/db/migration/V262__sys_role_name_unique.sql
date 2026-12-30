-- =====================================================================
-- V262__sys_role_name_unique.sql — 角色名称唯一补库层兜底 (校验矩阵刀①)
--   (原起草为 V259, 与 main 上 V259__payroll_drop_salary_stop 撞号, 让号至 V262)
--   BR-SYS-3「角色名称唯一」此前只有应用层查重 (SysadminRoleService.requireNameFree),
--   并发窗口 (两次同名 create 同时通过查重) 可建出同名活行。补 partial 唯一索引,
--   判据与 @TableLogic 查重一致: 只看未删行, 逻辑删行不占名 (role-delete 后可用同名重建)。
--
--   上线前存量预检 (有结果须先人工清, 本迁移会因撞行失败 —— 不自动删):
--     SELECT name, count(*) FROM sys_role WHERE deleted = FALSE GROUP BY name HAVING count(*) > 1;
--     SELECT username, count(*) FROM sys_user WHERE deleted = FALSE GROUP BY username HAVING count(*) > 1;
--   (第二条对 uk_sys_user_username 同理, V1 起即存在; 此处一并留档便于生产核对。)
-- =====================================================================

CREATE UNIQUE INDEX uk_sys_role_name ON sys_role (name) WHERE NOT deleted;
COMMENT ON INDEX uk_sys_role_name IS 'BR-SYS-3: 角色名唯一 (排除逻辑删; 应用层 requireNameFree 的 DB 兜底)';
