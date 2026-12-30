-- =====================================================================
-- V304__patch_card_time_limit_config.sql — 补卡时限与当月限制 (2026-12-15 补卡时限刀)
--   1) sys_config 单键 attendance.patch_card_days = '7': 补卡时限天数全局默认
--      (可补天数窗口 APR-1131 原仅组级 patch_card_days, 组 NULL = 不限;
--      本刀起组 NULL/未挂组回落全局 7, 组值仍优先; 0 = 仅当天)。
--   2) sys_config 单键 attendance.patch_card_current_month_only = 'true':
--      补卡仅限当月开关 (开 = 补卡日期须与今天同自然月, 新闸 APR-1151,
--      闸序在天数窗口后月限前; 关 = 不拦跨月)。
--   * 写端点 system/config/SystemController.patchCardDaysSave/patchCardCurrentMonthSave
--     (DICT 点, 照 checkinPhotoSave 先例), 考勤设置「打卡方式」签打卡参数卡维护, 免重启。
--   * 考勤域经 AttendanceSysConfigRefMapper 只读同键 (自持副本 + parity 钉双源);
--     缺行/脏值保守回落 7/true (AttendanceApprovalPropsQuery 同口径), 本 seed 仅为界面初值可见。
-- =====================================================================

INSERT INTO sys_config (config_name, config_key, config_value, is_system)
SELECT '补卡时限天数', 'attendance.patch_card_days', '7', TRUE
 WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'attendance.patch_card_days');

INSERT INTO sys_config (config_name, config_key, config_value, is_system)
SELECT '补卡仅限当月', 'attendance.patch_card_current_month_only', 'true', TRUE
 WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'attendance.patch_card_current_month_only');