-- =====================================================================
-- V308__pm_role_scope_mine.sql — PM 角色数据域收窄 (生产越权修复)
--   背景: V4 种预置 PM 角色时 data_scope 填了若依默认 1 (全部), 而该列在业务域
--   是 mine 行裁总开关 (RoleViewService.scopeOf 判 1→all; BootstrapNarrower 对
--   scope=all 角色整体跳过行裁) —— dev/test 由 db/seed/auth.sql 改成 5, 生产
--   Flyway-only 未灌 seed 仍为 1, 挂 pm 角色账号登录看见全公司项目。
--   同 V187 (approval_staff 越权修复) 修法; PM 基线本应 mine (SysadminConstants.BASES),
--   改 5 后回落 base=pm scope=mine → projects 及连带 mine 键按负责人/成员/助理行裁。
--   幂等, 其余角色零影响。
-- =====================================================================

UPDATE sys_role
   SET data_scope = 5
 WHERE role_key = 'pm'
   AND data_scope <> 5;