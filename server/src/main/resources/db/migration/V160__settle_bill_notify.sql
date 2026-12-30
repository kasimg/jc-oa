-- =====================================================================
-- V160__settle_bill_notify.sql — 结算单链通知模板 + 路由种子
--   * 9 枚模板: 待财务审批 / 待上传盖章件与发票 / 已退回 / 待财务确认 / 已驳回 /
--     待付款 / 支付成功 / 支付失败 / 失败重付回待付款
--   * 变量契约与 SettleBillNotifyTemplateSource 一一对应 (标题+正文占位符集合 = variables 声明集合)
--   * 路由: 一条 = 模板 × 受众 × 渠道 × 跳转。
--     site: 内部节点跳 /settle, 供应商门户跳 /portal/settle (同 V75 惯例);
--     push: 供应商不出 app, 只给内部四个待办节点 (财务审批/财务确认/打款×2) 推 /pages/todo/todo (同 V81 惯例)
-- =====================================================================

INSERT INTO sys_msg_template (msg_type, name, title_tpl, content_tpl, default_title, default_content, variables, remark) VALUES
    ('settle_bill_gen', '结算单待财务审批', '结算单待财务审批',
     '结算单{billCode}（{supplierName}, 付款月份 {payMonth}, 结算金额 {amount}）已生成, 待您审批。',
     '结算单待财务审批',
     '结算单{billCode}（{supplierName}, 付款月份 {payMonth}, 结算金额 {amount}）已生成, 待您审批。',
     '["billCode","supplierName","payMonth","amount"]', '变量契约: 结算单 (amount=结算金额)'),
    ('settle_bill_approved', '结算单待上传盖章件与发票', '结算单待上传盖章件与发票',
     '结算单{billCode}（{supplierName}, 付款月份 {payMonth}, 结算金额 {amount}）已审批通过, 请及时上传盖章件与发票。',
     '结算单待上传盖章件与发票',
     '结算单{billCode}（{supplierName}, 付款月份 {payMonth}, 结算金额 {amount}）已审批通过, 请及时上传盖章件与发票。',
     '["billCode","supplierName","payMonth","amount"]', '变量契约: 结算单 (amount=结算金额)'),
    ('settle_bill_returned', '结算单已退回', '结算单已退回',
     '结算单{billCode}已退回, 退回意见: {reason}。',
     '结算单已退回',
     '结算单{billCode}已退回, 退回意见: {reason}。',
     '["billCode","reason"]', '变量契约: 结算单退回'),
    ('settle_bill_fin_pending', '结算单待财务确认', '结算单待财务确认',
     '结算单{billCode}（{supplierName}, 付款月份 {payMonth}, 结算金额 {amount}）供应商已上传盖章件与发票, 待您确认。',
     '结算单待财务确认',
     '结算单{billCode}（{supplierName}, 付款月份 {payMonth}, 结算金额 {amount}）供应商已上传盖章件与发票, 待您确认。',
     '["billCode","supplierName","payMonth","amount"]', '变量契约: 结算单 (amount=结算金额)'),
    ('settle_bill_rejected', '结算单已驳回', '结算单已驳回',
     '结算单{billCode}已被驳回, 驳回意见: {reason}。',
     '结算单已驳回',
     '结算单{billCode}已被驳回, 驳回意见: {reason}。',
     '["billCode","reason"]', '变量契约: 结算单驳回'),
    ('settle_bill_pay_pending', '结算单待付款', '结算单待付款',
     '结算单{billCode}（{supplierName}, 付款月份 {payMonth}, 结算金额 {amount}）已确认无误, 待您付款。',
     '结算单待付款',
     '结算单{billCode}（{supplierName}, 付款月份 {payMonth}, 结算金额 {amount}）已确认无误, 待您付款。',
     '["billCode","supplierName","payMonth","amount"]', '变量契约: 结算单 (amount=结算金额)'),
    ('settle_bill_paid', '结算单支付成功', '结算单支付成功',
     '结算单{billCode}（{supplierName}, 付款月份 {payMonth}, 结算金额 {amount}）支付成功。',
     '结算单支付成功',
     '结算单{billCode}（{supplierName}, 付款月份 {payMonth}, 结算金额 {amount}）支付成功。',
     '["billCode","supplierName","payMonth","amount"]', '变量契约: 结算单 (amount=结算金额)'),
    ('settle_bill_pay_failed', '结算单支付失败', '结算单支付失败',
     '结算单{billCode}（{supplierName}, 付款月份 {payMonth}, 结算金额 {amount}）支付失败, 请留意后续重新付款安排。',
     '结算单支付失败',
     '结算单{billCode}（{supplierName}, 付款月份 {payMonth}, 结算金额 {amount}）支付失败, 请留意后续重新付款安排。',
     '["billCode","supplierName","payMonth","amount"]', '变量契约: 结算单 (amount=结算金额)'),
    ('settle_bill_repay_pending', '结算单重新待付款', '结算单待付款',
     '结算单{billCode}（{supplierName}, 付款月份 {payMonth}, 结算金额 {amount}）支付失败后已重新发起, 待您付款。',
     '结算单待付款',
     '结算单{billCode}（{supplierName}, 付款月份 {payMonth}, 结算金额 {amount}）支付失败后已重新发起, 待您付款。',
     '["billCode","supplierName","payMonth","amount"]', '变量契约: 结算单 (amount=结算金额)');

-- ---------------------------------------------------------------------
-- site 路由 9 条: 财务审批/财务确认/打款权限点持有人 + 供应商门户五端
-- ---------------------------------------------------------------------
INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark) VALUES
    ('settle_bill_gen',         'POINT', 'settle.finApprove', 'site', '/settle', TRUE, '成单 → 财务审批权限人 (bill-approve 端点权限点)'),
    ('settle_bill_approved',    'SUPPLIER',  NULL, 'site', '/portal/settle', TRUE, '财务审批通过 → 供应商 (待上传盖章件与发票)'),
    ('settle_bill_returned',    'SUPPLIER',  NULL, 'site', '/portal/settle', TRUE, '财务审批退回 → 供应商'),
    ('settle_bill_fin_pending', 'POINT', 'bill.confirm',      'site', '/settle', TRUE, '供应商上传 → 财务确认权限人 (bill-finance-confirm 端点权限点)'),
    ('settle_bill_rejected',    'SUPPLIER',  NULL, 'site', '/portal/settle', TRUE, '财务确认驳回 → 供应商'),
    ('settle_bill_pay_pending', 'POINT', 'settle.pay',        'site', '/settle', TRUE, '财务确认通过 → 结算打款权限人 (mark-paid 端点权限点)'),
    ('settle_bill_paid',        'SUPPLIER',  NULL, 'site', '/portal/settle', TRUE, '支付成功 → 供应商'),
    ('settle_bill_pay_failed',  'SUPPLIER',  NULL, 'site', '/portal/settle', TRUE, '支付失败 → 供应商'),
    ('settle_bill_repay_pending', 'POINT', 'settle.pay',       'site', '/settle', TRUE, '支付失败重付 (回待付款) → 结算打款权限人 (bill-repay 端点权限点)');

-- ---------------------------------------------------------------------
-- push 路由 4 条: 供应商不出 app, 只推内部待办节点 (同 V81, 跳 app 待办页)
-- ---------------------------------------------------------------------
INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark) VALUES
    ('settle_bill_gen',           'POINT', 'settle.finApprove', 'push', '/pages/todo/todo', TRUE, '成单 → 财务审批权限人 (app 审批提醒)'),
    ('settle_bill_fin_pending',   'POINT', 'bill.confirm',      'push', '/pages/todo/todo', TRUE, '供应商已传材料 → 财务确认权限人 (app 提醒)'),
    ('settle_bill_pay_pending',   'POINT', 'settle.pay',        'push', '/pages/todo/todo', TRUE, '待付款 → 打款权限人 (app 提醒)'),
    ('settle_bill_repay_pending', 'POINT', 'settle.pay',        'push', '/pages/todo/todo', TRUE, '失败重付回待付款 → 打款权限人 (app 提醒)');
