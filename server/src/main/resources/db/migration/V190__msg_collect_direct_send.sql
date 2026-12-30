-- =====================================================================
-- V190__msg_collect_direct_send.sql — 直投消息收编进通知基座 (四域九模板)
--   * 背景: 审批/考勤/工资条/供应商四条业务线此前绕过 NotifyWriteService 直调
--     MsgWriteService.notifyReceivers —— 文案在业务 Constants 写死, 管理端改模板
--     不生效, 也永远发不出 push。本迁移把九枚文案落进 sys_msg_template + 路由,
--     代码侧四个域 NotifyTemplateSource (Approval/Attendance/Payroll/Supplier)
--     同批注册契约, 业务调用改走基座 send。
--   * approval_todo: V6 种子占位符是中文形状 ({流程名}), 与基座渲染正则
--     (字母开头) 不符, 播种以来无消费方 —— 本批 UPDATE 成英文契约 + 直投时代
--     实际在用的文案 (形状零漂移)。
--   * 受众一律 RECEIVERS (scope.receivers, 收件人由业务侧现算 —— 与直投行为
--     同构); 渠道一律 site, push 由管理端按需在模板界面加路由行。
--   * 供应商两枚结果通知的 jump_url 沿直投现状 "supplier/{code}" (无前导斜杠,
--     app 深链同吃该值), submit 带页签参数。
--   * msg_type 变更注意: 供应商结果通知原硬编码中文「公告」仅作前端渲染借用,
--     新 key 在 web biz/messages.ts 同批补 tone/icon 映射; 存量旧行的 msg_type
--     不回改 (历史消息保持原样可读)。
-- =====================================================================

-- ---------- 1. approval_todo (V6 行) 改英文变量契约, 文案取直投时代实际形状 ----------
UPDATE sys_msg_template
   SET title_tpl   = '{formType}审批 · {initiatorName}',
       content_tpl = '事由: {reason}',
       default_title   = '{formType}审批 · {initiatorName}',
       default_content = '事由: {reason}',
       variables = '["formType","initiatorName","reason"]',
       remark = '变量契约: 审批待办 (V190 收编自直投, 原 V6 中文占位符从未被消费)'
 WHERE msg_type = 'approval_todo';

-- ---------- 2. 八枚新模板 ----------
INSERT INTO sys_msg_template (msg_type, name, title_tpl, content_tpl, default_title, default_content, variables, remark) VALUES
    ('approval_done', '审批结果', '你的{formType}审批{result}',
     '事由: {reason}',
     '你的{formType}审批{result}', '事由: {reason}',
     '["formType","result","reason"]', '变量契约: 审批终局, result=已通过/已驳回 (V190 收编自直投)'),
    ('approval_cc', '审批抄送', '抄送 · {formType}审批 · {initiatorName}',
     '事由: {reason}',
     '抄送 · {formType}审批 · {initiatorName}', '事由: {reason}',
     '["formType","initiatorName","reason"]', '变量契约: 跨节点抄送, 只读不办 (V190 收编自直投)'),
    ('approval_urge', '审批催办', '催办 · {formType}审批 · {initiatorName}',
     '事由: {reason}',
     '催办 · {formType}审批 · {initiatorName}', '事由: {reason}',
     '["formType","initiatorName","reason"]', '变量契约: 当前节点未处理审批人每人一条 (V190 收编自直投)'),
    ('approval_handover', '审批交接', '{fromName} 的审批已交接给你',
     '{count} 条在途审批已移交给你，请到「待我审批」处理',
     '{fromName} 的审批已交接给你', '{count} 条在途审批已移交给你，请到「待我审批」处理',
     '["fromName","count"]', '变量契约: 离职/换岗交接给接手人 (V190 收编自直投)'),
    ('attendance_confirm_invite', '考勤确认邀请', '{month} 月考勤确认邀请',
     '{year} 年 {month} 月考勤已生成，请前往「我的考勤」核对并确认',
     '{month} 月考勤确认邀请', '{year} 年 {month} 月考勤已生成，请前往「我的考勤」核对并确认',
     '["year","month"]', '变量契约: 月度确认全员发送 (V190 收编自直投)'),
    ('attendance_confirm_remind', '考勤确认提醒', '{month} 月考勤待确认提醒',
     '{year} 年 {month} 月考勤已生成，请前往「我的考勤」核对并确认',
     '{month} 月考勤待确认提醒', '{year} 年 {month} 月考勤已生成，请前往「我的考勤」核对并确认',
     '["year","month"]', '变量契约: 只对未确认者催 (V190 收编自直投)'),
    ('payslip_send', '工资条发放', '{month}月工资条已发放',
     '{year}年{month}月工资条已发放，请到「我的工资条」查看明细并确认',
     '{month}月工资条已发放', '{year}年{month}月工资条已发放，请到「我的工资条」查看明细并确认',
     '["year","month"]', '变量契约: 工资条批次发放 (V190 收编自直投)'),
    ('supplier_change_submit', '供应商变更待确认', '供应商信息变更待商务确认',
     '{supplierName} 提交信息变更（{reqCode}，{fieldCount} 个字段），等你确认。涉及项目：{projects}',
     '供应商信息变更待商务确认', '{supplierName} 提交信息变更（{reqCode}，{fieldCount} 个字段），等你确认。涉及项目：{projects}',
     '["supplierName","reqCode","fieldCount","projects"]',
     '变量契约: 收件人=商务总监启用账号; supplierCode 只喂 jump_url 不入契约 (V190 收编自直投, 原 msg_type 借用 approval_todo)');

-- 供应商结果两枚 (共用 ReviewVars; 生效正文无 {reason} 占位)
INSERT INTO sys_msg_template (msg_type, name, title_tpl, content_tpl, default_title, default_content, variables, remark) VALUES
    ('supplier_change_approved', '供应商变更生效', '信息变更已生效',
     '{reqCode}：主档已更新',
     '信息变更已生效', '{reqCode}：主档已更新',
     '["reqCode"]',
     '变量契约: 收件人=该档门户账号; reason/supplierCode 由 values() 带出不入契约 (V190 收编自直投, 原 msg_type 硬编码「公告」)'),
    ('supplier_change_rejected', '供应商变更驳回', '信息变更被驳回',
     '{reqCode}：{reason}',
     '信息变更被驳回', '{reqCode}：{reason}',
     '["reqCode","reason"]',
     '变量契约: 收件人=该档门户账号; supplierCode 由 values() 带出不入契约 (V190 收编自直投, 原 msg_type 硬编码「公告」)');

-- ---------- 3. site 路由十一条 (受众 RECEIVERS, 收件人由业务侧现算) ----------
INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark) VALUES
    ('approval_todo',              'RECEIVERS', NULL, 'site', '/approval', TRUE, '待办 → 当前节点审批人 (审批中心处理)'),
    ('approval_done',              'RECEIVERS', NULL, 'site', '/approval', TRUE, '终局 → 发起人'),
    ('approval_cc',                'RECEIVERS', NULL, 'site', '/approval', TRUE, '抄送 → cc 行成员'),
    ('approval_urge',              'RECEIVERS', NULL, 'site', '/approval', TRUE, '催办 → 当前节点审批人'),
    ('approval_handover',          'RECEIVERS', NULL, 'site', '/approval', TRUE, '交接 → 接手人'),
    ('attendance_confirm_invite',  'RECEIVERS', NULL, 'site', '/my-attendance', TRUE, '确认邀请 → 月行员工 (门户我的考勤确认)'),
    ('attendance_confirm_remind',  'RECEIVERS', NULL, 'site', '/my-attendance', TRUE, '未确认提醒 → 未确认员工'),
    ('payslip_send',               'RECEIVERS', NULL, 'site', '/my-payslip', TRUE, '工资条 → 批行员工 (门户我的工资条)'),
    ('supplier_change_submit',     'RECEIVERS', NULL, 'site', '/supplier/{supplierCode}?tab=change', TRUE, '变更提交 → 商务总监 (直达变更页签)'),
    ('supplier_change_approved',   'RECEIVERS', NULL, 'site', 'supplier/{supplierCode}', TRUE, '变更生效 → 门户账号 (沿直投现状无前导斜杠)'),
    ('supplier_change_rejected',   'RECEIVERS', NULL, 'site', 'supplier/{supplierCode}', TRUE, '变更驳回 → 门户账号');
