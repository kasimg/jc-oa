-- =====================================================================
-- V296__checkin_photo_required_config.sql — 打卡需拍照开关 (2026-11-25 拍照配置化刀)
--   * sys_config 单键 checkin.photo_required: true = 打卡必拍照 (缺省行为不变);
--     false = 范围内打卡免拍照; 外勤打卡必拍不受开关影响 (FIELD_PHOTO_REQUIRED 服务端兜底)。
--   * 写端点 system/config/SystemController.checkinPhotoSave (DICT 点, 照 payTimingSave 先例);
--     打卡域经 CheckinConfigRefMapper 只读同键, 经 /api/checkin/self 的 photoRequired 下发 App。
--   * 缺行回落 true (ConfigService/CheckinQueryService 同口径), 本 seed 仅为界面初值可见。
-- =====================================================================

INSERT INTO sys_config (config_name, config_key, config_value, is_system)
SELECT '打卡需拍照', 'checkin.photo_required', 'true', TRUE
 WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'checkin.photo_required');