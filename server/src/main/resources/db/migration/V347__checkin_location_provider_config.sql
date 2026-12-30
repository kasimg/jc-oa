-- =====================================================================
-- V347__checkin_location_provider_config.sql — 打卡定位方式切换 (2026-12-24)
--   * sys_config 单键 checkin.location_provider: amap = 高德定位 (GCJ02) / system = 手机系统定位 (WGS84);
--     缺行/脏值回落 amap (ConfigService/CheckinQueryService 同口径)。
--   * 写端点 system/config/SystemController.checkinLocationProviderSave (DICT 点);
--     打卡域经 CheckinConfigRefMapper 只读同键, 经 /api/checkin/self 的 locationProvider 下发 App。
--   * 本迁移仅界面初值可见 (INSERT ... WHERE NOT EXISTS), 幂等重放。
-- =====================================================================

INSERT INTO sys_config (config_name, config_key, config_value, is_system)
SELECT '打卡定位方式', 'checkin.location_provider', 'amap', TRUE
 WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'checkin.location_provider');