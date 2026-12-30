-- =====================================================================
-- V293__payroll_unseal_notify.sql — 薪酬解封通知 (方案 v2 第二刀 D21)
--   1) 新增模板 payslip_unseal: 工资条已发送月份取消确认 (解封计薪) 时通知相关员工,
--      变量契约 year/month (与 PayrollNotifyTemplateSource.UNSEAL 逐字对应)。
--   2) 启用站内信路由: 受众 RECEIVERS (收件人由业务侧现算 = 该组该月已发送工资条批行员工),
--      渠道 site, 跳转门户「我的工资条」。App 推送不走同步外呼, 由 MsgRealtimeSource 扫已提交
--      sys_message 行异步触发 (照 V190 payslip_send 先例)。
-- =====================================================================

INSERT INTO sys_msg_template (msg_type, name, title_tpl, content_tpl, default_title, default_content, variables, remark) VALUES
    ('payslip_unseal', '工资条解封通知', '{month}月工资条将重新核算',
     '{year}年{month}月工资条已解封重算，最终金额以重新发送的工资条为准',
     '{month}月工资条将重新核算', '{year}年{month}月工资条已解封重算，最终金额以重新发送的工资条为准',
     '["year","month"]', '变量契约: 工资条已发送月份解封计薪 (D21), 通知相关员工');

INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark) VALUES
    ('payslip_unseal', 'RECEIVERS', NULL, 'site', '/my-payslip', TRUE,
     '工资条解封 → 已发送批行员工 (门户我的工资条)');