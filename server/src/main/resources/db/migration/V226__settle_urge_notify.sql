-- =====================================================================
-- V226__settle_urge_notify.sql — 结算申请催办真发站内信 (2026-11-07 拍板)
--   * 背景: /settle/urge-pm 此前只落 settle_urge_log 留痕, 被催的项目负责人什么也收不到;
--     弹窗里的「消息预览」是前端模板现拼, 与任何实发内容都无关。
--   * 本迁移登记模板 settle_urge (变量契约与 SettleUrgeNotifyTemplateSource 一一对应:
--     标题+正文占位符集合 = variables 声明集合) + 两条路由:
--       site → 站内信, 跳 web /settle; push → App 推送, 跳 app 结算管理页 (未配中继时渠道静默禁用)。
--   * 受众 = RECEIVERS (scope.receivers): 收件人由催办现算 = 被催人当月未完成申请的发起账号中的启用者
--     (老行缺发起账号才按显示名反查), 不走角色/权限点解析。
--   * 有意不挂 ADMIN 受众: 催办是点名提醒某一位项目负责人, 别人收不到 (V180「结算链管理员全知」
--     只覆盖审批链时点, 不含催办)。
--   * 正文只由服务端组装 (前端只提供 {note} 这一个变量), 弹窗预览与实发同走 NotifyWriteService.render。
-- =====================================================================

INSERT INTO sys_msg_template (msg_type, name, title_tpl, content_tpl, default_title, default_content, variables, remark) VALUES
    ('settle_urge', '结算申请催办', '结算申请催办：{month}',
     '{operator} 催你尽快完成 {month} 的结算申请：还有 {undoneCount} 张未完成（{supplierNames}）。{note}',
     '结算申请催办：{month}',
     '{operator} 催你尽快完成 {month} 的结算申请：还有 {undoneCount} 张未完成（{supplierNames}）。{note}',
     '["month","operator","undoneCount","supplierNames","note"]',
     '变量契约: 结算催办 (财务在催促看板手动发起; note = 催办说明, 可为空串; 收件人 = 被催项目负责人账号)');

INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark) VALUES
    ('settle_urge', 'RECEIVERS', NULL, 'site', '/settle', TRUE, '结算催办 → 被催项目负责人 (站内信)'),
    ('settle_urge', 'RECEIVERS', NULL, 'push', '/pages/settles/settles', TRUE, '结算催办 → 被催项目负责人 (app 提醒)');
