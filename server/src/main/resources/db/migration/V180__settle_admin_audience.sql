-- =====================================================================
-- V180__settle_admin_audience.sql — 结算链通知全时点挂 ADMIN 受众 (管理员全知)
--   * ADMIN 受众 = admin 角色绑定启用账号 (msg AdminAudienceSource); audience_param 忽略
--   * jump_url 对 admin 特化: 站内信按域直达 web 结算详情 (apply/bill 两形), 推送统一 app 待办 ——
--     不沿用派生源行 (SUPPLIER 受众行是 /portal/settle 门户路径, admin 跳它不对)
--   * DISTINCT ON (模板×渠道): 同模板同渠道多受众行 (done 的 INITIATOR+SUPPLIER) 只派生一条,
--     否则同语句内 NOT EXISTS 看不见自己已插的行必撞 uk_sys_msg_route
--   * 幂等: 同模板×渠道已有 ADMIN 行不重插 (uk_sys_msg_route 同形状)
--   * 将来结算链新增时点, 照本式补挂即可 (或直接在时点迁移里多写一行 ADMIN)
-- =====================================================================
INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark)
SELECT DISTINCT ON (r.template_key, r.channel)
       r.template_key, 'ADMIN', r.audience_param, r.channel,
       CASE WHEN r.channel = 'push' THEN '/pages/todo/todo'
            WHEN r.template_key LIKE 'settle_bill%' THEN '/settle?billId={billCode}'
            ELSE '/settle?id={applyCode}' END,
       TRUE, '结算链管理员全知 (V180)'
FROM sys_msg_route r
WHERE r.template_key IN (
        -- 结算申请链 (V75 site 7 行 / V81 push 5 行, 含 supplier_confirm)
        'settle_apply_submitted', 'supplier_confirm', 'settle_apply_gm', 'settle_apply_fin',
        'settle_apply_done', 'settle_rejected',
        -- 结算单链 (V160 site 9 行 / push 4 行)
        'settle_bill_gen', 'settle_bill_approved', 'settle_bill_returned', 'settle_bill_fin_pending',
        'settle_bill_rejected', 'settle_bill_pay_pending', 'settle_bill_paid', 'settle_bill_pay_failed',
        'settle_bill_repay_pending')
  AND r.deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM sys_msg_route e
      WHERE e.template_key = r.template_key
        AND e.audience_code = 'ADMIN'
        AND e.channel = r.channel
        AND e.deleted = FALSE)
ORDER BY r.template_key, r.channel;
