-- =====================================================================
-- V299__checkin_liveness_required_config.sql — 打卡需活体开关 (2026-11-26 活体配置化刀)
--   * sys_config 单键 checkin.liveness_required: true = 启用活体检测 (缺省行为不变);
--     false = 跳过活体段 (恒空结论, 不判活体)。照 checkin.photo_required 全链先例。
--   * 活体仍依赖人脸通道 (mock 恒过 / tencent 不提供 / baidu 真静态活体); 开关只闸是否跑活体段。
--   * 写端点 system/config/SystemController.checkinLivenessSave (DICT 点, 照 checkinPhotoSave);
--     打卡域经 CheckinConfigRefMapper 只读同键, 采集段 CheckinCaptureService.liveness 闸。
--   * 缺行回落 true (ConfigService/CheckinQueryService 同口径), 本 seed 仅为界面初值可见。
-- =====================================================================

INSERT INTO sys_config (config_name, config_key, config_value, is_system)
SELECT '打卡需活体', 'checkin.liveness_required', 'true', TRUE
 WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'checkin.liveness_required');