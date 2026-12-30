-- =====================================================================
-- V75__msg_route.sql — 消息路由表 + 结算流转模板补齐 (模板+受众+渠道=路由)
--   * sys_msg_route: 一条路由 = 模板 × 语义受众 × 渠道 × 跳转地址; 模板 key 引用 sys_msg_template
--   * 受众 code 由后端 AudienceSource bean 解析成 sys_user.id 集合; 渠道 code 由 NotifyChannelWriter bean 投递
--   * 结算流转 4 个新模板 + 存量 supplier_confirm / settle_rejected 文案与变量契约对齐
--   * 变量名统一英文 (前端中文标签由后端 /msg/templates 下发); 标题+正文占位符集合 = variables 声明集合
-- =====================================================================

CREATE TABLE sys_msg_route (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    template_key   VARCHAR(50)  NOT NULL,      -- sys_msg_template.msg_type
    audience_code  VARCHAR(30)  NOT NULL,      -- INITIATOR / BIZ_OWNER / POINT / SUPPLIER
    audience_param VARCHAR(100),               -- POINT 受众的权限点; 其余为 NULL
    channel        VARCHAR(30)  NOT NULL,      -- 渠道 bean code, 现仅 site (站内信)
    jump_url       VARCHAR(255),               -- 点击跳转 (内部 /settle, 供应商 /portal/settle)
    enabled        BOOLEAN      NOT NULL DEFAULT TRUE,
    remark         VARCHAR(500),
    created_by     BIGINT,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by     BIGINT,
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted        BOOLEAN      NOT NULL DEFAULT FALSE
);
-- 同一模板下 (受众, 参数, 渠道) 唯一; 逻辑删行不占位
CREATE UNIQUE INDEX uk_sys_msg_route ON sys_msg_route
    (template_key, audience_code, coalesce(audience_param, ''), channel) WHERE deleted = FALSE;
CREATE INDEX idx_sys_msg_route_template ON sys_msg_route (template_key) WHERE deleted = FALSE;
COMMENT ON TABLE sys_msg_route IS '消息路由: 一条 = 模板×受众×渠道 (新增渠道只加 NotifyChannelWriter bean + 路由行)';

-- ---------------------------------------------------------------------
-- 存量模板文案/变量契约修正 (V6 种子键保持不变, 正文改成结算流转实义)
-- ---------------------------------------------------------------------
UPDATE sys_msg_template SET
    name = '供应商确认待办',
    title_tpl = '结算申请待您确认',
    content_tpl = '{initiator}提交的结算申请{applyCode}（{supplierName} / {projectName}, 结算周期 {month}, 金额合计 {amount}）待您确认, 请及时处理。',
    default_title = '结算申请待您确认',
    default_content = '{initiator}提交的结算申请{applyCode}（{supplierName} / {projectName}, 结算周期 {month}, 金额合计 {amount}）待您确认, 请及时处理。',
    variables = '["applyCode","projectName","supplierName","month","amount","initiator"]'::jsonb,
    remark = '变量契约: 结算申请 (amount=金额合计)',
    updated_at = now()
WHERE msg_type = 'supplier_confirm';

UPDATE sys_msg_template SET
    name = '结算申请驳回',
    title_tpl = '结算申请被驳回',
    content_tpl = '结算申请{applyCode}在{node}被驳回, 驳回意见: {reason}。',
    default_title = '结算申请被驳回',
    default_content = '结算申请{applyCode}在{node}被驳回, 驳回意见: {reason}。',
    variables = '["applyCode","node","reason"]'::jsonb,
    remark = '变量契约: 结算申请驳回 (node=审批节点)',
    updated_at = now()
WHERE msg_type = 'settle_rejected';

-- ---------------------------------------------------------------------
-- 结算流转新增模板 (变量契约与 SettleNotifyTemplateSource 一一对应)
-- ---------------------------------------------------------------------
INSERT INTO sys_msg_template (msg_type, name, title_tpl, content_tpl, default_title, default_content, variables, remark) VALUES
    ('settle_apply_submitted', '结算申请待商务审批', '结算申请待商务审批',
     '{initiator}提交的结算申请{applyCode}（{supplierName} / {projectName}, 结算周期 {month}, 金额合计 {amount}）待您审批, 请及时处理。',
     '结算申请待商务审批',
     '{initiator}提交的结算申请{applyCode}（{supplierName} / {projectName}, 结算周期 {month}, 金额合计 {amount}）待您审批, 请及时处理。',
     '["applyCode","projectName","supplierName","month","amount","initiator"]', '变量契约: 结算申请 (amount=金额合计)'),
    ('settle_apply_gm', '结算申请待总经办审批', '结算申请待总经办审批',
     '结算申请{applyCode}（{supplierName} / {projectName}, 金额合计 {amount}）已完成供应商确认, 待您审批。',
     '结算申请待总经办审批',
     '结算申请{applyCode}（{supplierName} / {projectName}, 金额合计 {amount}）已完成供应商确认, 待您审批。',
     '["applyCode","projectName","supplierName","amount"]', '变量契约: 结算申请 (amount=金额合计)'),
    ('settle_apply_fin', '结算申请待财务审批', '结算申请待财务审批',
     '结算申请{applyCode}（{supplierName} / {projectName}, 金额合计 {amount}）已完成总经办审批, 待您审批。',
     '结算申请待财务审批',
     '结算申请{applyCode}（{supplierName} / {projectName}, 金额合计 {amount}）已完成总经办审批, 待您审批。',
     '["applyCode","projectName","supplierName","amount"]', '变量契约: 结算申请 (amount=金额合计)'),
    ('settle_apply_done', '结算申请已结算', '结算申请已结算',
     '结算申请{applyCode}（{supplierName} / {projectName}, 金额合计 {amount}）已结算完成。',
     '结算申请已结算',
     '结算申请{applyCode}（{supplierName} / {projectName}, 金额合计 {amount}）已结算完成。',
     '["applyCode","projectName","supplierName","amount"]', '变量契约: 结算申请 (amount=金额合计)');

-- ---------------------------------------------------------------------
-- 结算流转路由种子 (7 条: 提交通知商务负责人 / 供应商确认 / 总经办 / 财务 / 完成双端 / 驳回通知发起人)
-- ---------------------------------------------------------------------
INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark) VALUES
    ('settle_apply_submitted', 'BIZ_OWNER', NULL, 'site', '/settle', TRUE, '提交/重提 → 项目商务负责人'),
    ('supplier_confirm',       'SUPPLIER',  NULL, 'site', '/portal/settle', TRUE, '到达供应商确认 → 供应商账号'),
    ('settle_apply_gm',        'POINT', 'settle.approve',    'site', '/settle', TRUE, '供应商确认后 → 总经办审批权限人'),
    ('settle_apply_fin',       'POINT', 'settle.finApprove', 'site', '/settle', TRUE, '总经办通过后 → 财务审批权限人'),
    ('settle_apply_done',      'INITIATOR', NULL, 'site', '/settle', TRUE, '结算完成 → 发起人'),
    ('settle_apply_done',      'SUPPLIER',  NULL, 'site', '/portal/settle', TRUE, '结算完成 → 供应商账号'),
    ('settle_rejected',        'INITIATOR', NULL, 'site', '/settle', TRUE, '任一节点驳回 → 发起人');
