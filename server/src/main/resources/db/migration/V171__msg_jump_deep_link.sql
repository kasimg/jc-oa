-- =====================================================================
-- V171__msg_jump_deep_link.sql — 结算域站内信路由 jump_url 带单号 (app 深链直达详情)
--   * jump_url 支持模板占位符 (NotifyWriteService 发送时用同一变量集渲染):
--     申请域 → /settle?id={applyCode}, 结算单域 → /settle?billId={billCode}
--     (前端 id 即单号; web 端 ?id/?billId 暂不消费维持列表, app deeplink 转详情)
--   * 只动站内信 (site) 里内部受众的 /settle 行; 供应商门户 /portal/settle 与
--     推送 (push) 路由不动 —— 审批提醒的快批入口在 app 待办, 保持 V81 惯例
-- =====================================================================

UPDATE sys_msg_route SET jump_url = '/settle?id={applyCode}'
 WHERE channel = 'site' AND jump_url = '/settle'
   AND template_key IN ('settle_apply_submitted', 'settle_apply_gm', 'settle_apply_fin',
                        'settle_apply_done', 'settle_rejected');

UPDATE sys_msg_route SET jump_url = '/settle?billId={billCode}'
 WHERE channel = 'site' AND jump_url = '/settle'
   AND template_key IN ('settle_bill_gen', 'settle_bill_fin_pending',
                        'settle_bill_pay_pending', 'settle_bill_repay_pending');
