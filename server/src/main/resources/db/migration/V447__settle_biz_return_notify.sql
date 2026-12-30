-- =====================================================================
-- V447__settle_biz_return_notify.sql — 商务退回供应商站内信模板与路由
--   * 新增独立模板 settle_biz_returned (不与既有 settle_rejected 共用路由, 避免常规驳回/供应商自驳回误发供应商)
--   * 受众仅 SUPPLIER (对应供应商门户账号), 由商务退回核心服务按 status=2/3/4 逐家通知
-- =====================================================================

INSERT INTO sys_msg_template (msg_type, name, title_tpl, content_tpl, default_title, default_content, variables, remark)
VALUES
    ('settle_biz_returned', '结算申请商务退回', '结算申请商务退回',
     '结算申请{applyCode}已由项目商务负责人执行商务退回（{node}），退回原因：{reason}。请知悉，项目经理将按新价格修改明细后重新提交。',
     '结算申请商务退回',
     '结算申请{applyCode}已由项目商务负责人执行商务退回（{node}），退回原因：{reason}。请知悉，项目经理将按新价格修改明细后重新提交。',
     '["applyCode","node","reason"]'::jsonb, '变量契约: 商务退回 (node=商务退回)');

INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark)
VALUES
    ('settle_biz_returned', 'SUPPLIER', NULL, 'site', '/portal/settle?applyCode={applyCode}', TRUE,
     '商务退回 → 对应供应商门户账号 (仅待供应商确认/待总经办/待财务)');
