-- =====================================================================
-- V317__checkin_suspicious_notify.sql — 可疑打卡通知人事 (2026-12-07 可疑卡通知刀)
--   * 让号: 原 V302 → V303 → V312 → V314 → V315 → V317 (V302 已被结算线 settle_bill_payment 占, 2026-12-11 落 oa-dev2/
--     12-13 落 oa-dev3 未合 main; 迁移卫生「后来者让号改大」, 照 V287/settle 刀让号先例)
--   1) sys_config 单键 checkin.suspicious_notify_users: JSON 数组 (sys_user id 字符串),
--      空数组 = 未配置 → 发送时回落人事 hr 基线角色启用账号 (CheckinNotifier 两档);
--      写端点 system/config/SystemController.checkinSuspiciousNotifySave (DICT 点,
--      照 checkinPhotoSave 先例), 考勤设置「打卡方式」签打卡参数卡维护。
--   2) 新增模板 checkin_suspicious: 可疑卡 (result=2) 落库同事务通知,
--      变量契约 employeeName/punchType/time/reasons/pointName
--      (与 CheckinNotifyTemplateSource.SUSPICIOUS 逐字对应)。
--   3) 路由 RECEIVERS × site/push: 收件人业务现算 (配置名单过滤有效账号, 空则 hr 角色);
--      push 由 MsgRealtimeSource 扫已提交 sys_message 行异步触发 (照 V293 payslip_unseal
--      先例), 点击落 app 消息页; site 无跳转 = 铃铛落消息中心。
-- =====================================================================

INSERT INTO sys_config (config_name, config_key, config_value, is_system)
SELECT '可疑打卡通知接收人', 'checkin.suspicious_notify_users', '[]', TRUE
 WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'checkin.suspicious_notify_users');

INSERT INTO sys_msg_template (msg_type, name, title_tpl, content_tpl, default_title, default_content, variables, remark) VALUES
    ('checkin_suspicious', '可疑打卡提醒', '{employeeName} 可疑打卡提醒',
     '{time}，{employeeName} 的{punchType}打卡被判可疑（{reasons}），未计入考勤；打卡点：{pointName}。请及时核实处理。',
     '{employeeName} 可疑打卡提醒',
     '{time}，{employeeName} 的{punchType}打卡被判可疑（{reasons}），未计入考勤；打卡点：{pointName}。请及时核实处理。',
     '["employeeName","punchType","time","reasons","pointName"]', '变量契约: 可疑卡落库通知配置的接收人 (V317), 空则回落人事 hr 角色');

INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark) VALUES
    ('checkin_suspicious', 'RECEIVERS', NULL, 'site', NULL, TRUE,
     '可疑打卡 → 配置的接收人 (空则人事 hr 角色), 铃铛落消息中心'),
    ('checkin_suspicious', 'RECEIVERS', NULL, 'push', '/pages/message/message', TRUE,
     '可疑打卡 → 同上 (app 横幅, 点击落消息页)');