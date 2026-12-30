-- =====================================================================
-- V384__demand_default_handler_config__demand_default_handler_config.sql — 需求默认受理人配置键 (external agent demand)
--   * sys_config 单键 demand.default_handler_id: 启用的管理员 sys_user.id 字符串; 空 = 未配置。
--   * 写端点 POST /api/system/demandDefaultHandlerSave (DICT 点, 只收启用管理员);
--     需求预检/提交经 DemandSysConfigRefMapper 只读同键, 未指定受理人时路由给该管理员。
--   * 本迁移仅界面初值可见 (INSERT ... WHERE NOT EXISTS), 幂等重放。
-- =====================================================================

INSERT INTO sys_config (config_name, config_key, config_value, is_system)
SELECT '需求默认受理人', 'demand.default_handler_id', '', TRUE
 WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'demand.default_handler_id');
