-- =====================================================================
-- V238__reim_engine_seed.sql — 报销迁审批引擎 (刀3 切片① server 面):
--   * sys_dict 费用类型字典 expense_type: 报销 dictPick 控件绑定源, 码 1/2/3
--     照 reim.fee_type 值域 (ReimConstants.FEE_* 文本为 label, dictPick 值存选项文本);
--   * hros_approval_custom_type 报销行 (form_type=2100): 控件 dictPick/project/
--     amount/lines/attach, meta 照 ApprovalCtrlPropsValidator 保存口合法形状 (dictPick 绑
--     expense_type / project 必填〔原站「报销必须绑项目」口径〕/ lines 子控件 text+amount
--     金额列 / attach 发票凭证必填〔原轨发票必填语义迁引擎侧〕);
--   * hros_approval_flow_def 报销默认流程: 金额 ≤500 (op 5 小于等于) 单节点
--     seed_apr01, >500 走 defaultNodes seed_apr01→seed_apr02 序签; cond_dims NULL
--     = 全预设维 (controls 含 amount, 金额维自动可用);
--   * reim_reimbursement + approval_form_id: 引擎单回写锚 (提交建行存 form id,
--     通过/驳回/撤销按锚定位推状态; /launch 原生路径恒 NULL)。
--   幂等: 三段 INSERT 均 WHERE NOT EXISTS (运行期人事可改, 种子只补缺)。
-- =====================================================================

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
SELECT '费用类型', 'expense_type', 0, '报销组件费用类型 (码 1/2/3 照 reim fee_type 值域)'
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_type
                   WHERE dict_type = 'expense_type' AND deleted = FALSE);

INSERT INTO sys_dict_data (dict_type, dict_label, dict_value, dict_sort)
SELECT t.dict_type, t.dict_label, t.dict_value, t.dict_sort
FROM (VALUES
    ('expense_type', '项目费用', '1', 10),
    ('expense_type', '非项目费用', '2', 20),
    ('expense_type', '研发项目', '3', 30)
) AS t(dict_type, dict_label, dict_value, dict_sort)
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data d
                   WHERE d.dict_type = t.dict_type AND d.dict_label = t.dict_label
                     AND d.deleted = FALSE);

INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
SELECT 2100, '报销', '报销组件: 通过后回写待付款入 /ap 池 (刀3 迁引擎)', TRUE, NULL, FALSE,
  '{"controls":["dictPick","project","amount","lines","attach"],
    "meta":{
      "dictPick":{"name":"费用类型","required":true,"dictType":"expense_type"},
      "project":{"name":"关联项目","required":true},
      "amount":{"name":"金额"},
      "attach":{"name":"发票凭证","required":true},
      "lines":{"name":"费用明细","required":true,"children":[
        {"t":"text","name":"事项","required":false},
        {"t":"amount","name":"金额","required":true}]}}}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type
                   WHERE form_type = 2100 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree, scope_kind, scope_values,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2100, '报销默认审批-按金额分支',
  jsonb_build_array(
    jsonb_build_object(
      'kind', 'branch',
      'branches', jsonb_build_array(
        jsonb_build_object(
          'name', '500及以内-初审',
          'priority', 1,
          'conditions', jsonb_build_array(jsonb_build_object(
            'dim', 'amount', 'op', 5, 'values', '[]'::jsonb, 'value', 500)),
          'nodes', jsonb_build_array(jsonb_build_object(
            'kind', 'approver', 'mode', 'sequence', 'source', 'members',
            'userIds', (SELECT jsonb_build_array(u.id::text) FROM sys_user u
                         WHERE u.username = 'seed_apr01'))))),
      'defaultNodes', jsonb_build_array(
        jsonb_build_object('kind', 'approver', 'mode', 'sequence', 'source', 'members',
          'userIds', (SELECT jsonb_build_array(u.id::text) FROM sys_user u
                       WHERE u.username = 'seed_apr01')),
        jsonb_build_object('kind', 'approver', 'mode', 'sequence', 'source', 'members',
          'userIds', (SELECT jsonb_build_array(u.id::text) FROM sys_user u
                       WHERE u.username = 'seed_apr02'))))
  ),
  1, '[]'::jsonb, 1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2100 AND deleted = FALSE);

ALTER TABLE reim_reimbursement ADD COLUMN approval_form_id BIGINT;
CREATE INDEX idx_reim_approval_form ON reim_reimbursement (approval_form_id);
COMMENT ON COLUMN reim_reimbursement.approval_form_id IS
    '审批引擎单 id (V238 刀3 迁引擎; 引擎发起回写锚, /launch 原生路径 NULL)';
