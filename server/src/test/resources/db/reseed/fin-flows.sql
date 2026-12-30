-- =====================================================================
-- db/reseed/fin-flows.sql — V239 财务五流程种入行幂等补缺 (集成测试用)
--   背景: 「清 form_type>=2000」跨类污染同债, 种入行被同 fork 清理类卷走后
--   受害类例前自播种 (55559be0 ReimEngine 先例)。正文 = V239 迁移拷贝, 差一处:
--   scope_kind/scope_values 两列已随 V265 DROP, INSERT 列清单同步裁剪 (五行均全员)。
--   装载: FinFlowsSeedVocabularyTest / FinFlowsLaunchFlowTest @BeforeEach。
-- =====================================================================

-- =====================================================================
-- V239__fin_flows_seed.sql — 财务五条审批流程新录 (刀4 纯 seed 刀):
--   * 段一 sys_dict 四套: expense_flow_type (费用流程费用类型, 与报销 expense_type
--     两套独立)/ loan_method / pay_method / inv_head_type, dict_value 落码 1..n 照
--     V238 形状 (dictPick 值存选项文本快照);
--   * 段二演示标签两枚 + seed_apr02 绑定 (照 V237 形状): 原站「申请人 ∈ 指定几人」
--     折刀 2 empTag 条件维, 真实名单上线前画布改;
--   * 段三 hros_approval_custom_type 五行 (form_type 2110~2114, 纯备案零回写):
--     ext.meta 按实例 id 索引照 ApprovalCtrlConstants (首例=类型键, 续例=类型键#n;
--     dictPick/attach/amount/coAccount 恒单例, text/textarea/date/number 可多实例),
--     条目形状对照 ApprovalCtrlPropsValidator 保存口 (dictPick 必配 dictType);
--     发票 2113 与采购 2114 原站 lines 明细降级顶层平铺 (lines 子控件同型唯一是
--     存储形状限制, 多票/多物品一单待 lines 形状演进另刀);
--   * 段四 hros_approval_flow_def 五行 (def_kind 默认 1/scope_kind 1 全员/
--     cond_dims NULL = 全预设维, 列清单照 V238): 树键照引擎枚举
--     (kind approver/cc · mode sequence/any/all · source members/applicant_choice;
--     金额维 op 1=大于, empTag 集合维吃 values)。
--     「抄送:申请人自选」不走树内 cc applicant_choice 节点 —— mergeCc 归集快照传空
--     队列, 自选来源在 membersOf 即拒 (APR-1072, 引擎现状); 走发起请求 ccUserIds
--     既有通道 (appendSelfCc 链尾补留痕行), 发起口自选语义等价。
--   幂等: 各段 WHERE NOT EXISTS (运行期人事可改, 种子只补缺)。
-- =====================================================================

-- ──── 段一: 字典四套 ────

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
SELECT '费用类型', 'expense_flow_type', 0, '费用流程费用类型 (与报销 expense_type 两套独立)'
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_type
                   WHERE dict_type = 'expense_flow_type' AND deleted = FALSE);

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
SELECT '借款方式', 'loan_method', 0, '借款流程借款方式'
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_type
                   WHERE dict_type = 'loan_method' AND deleted = FALSE);

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
SELECT '付款方式', 'pay_method', 0, '付款流程付款方式 (内部码值不复用报销域)'
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_type
                   WHERE dict_type = 'pay_method' AND deleted = FALSE);

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
SELECT '抬头类型', 'inv_head_type', 0, '发票开具流程发票抬头类型'
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_type
                   WHERE dict_type = 'inv_head_type' AND deleted = FALSE);

INSERT INTO sys_dict_data (dict_type, dict_label, dict_value, dict_sort)
SELECT t.dict_type, t.dict_label, t.dict_value, t.dict_sort
FROM (VALUES
    ('expense_flow_type', '差旅费', '1', 10),
    ('expense_flow_type', '办公费', '2', 20),
    ('expense_flow_type', '招待费', '3', 30),
    ('expense_flow_type', '市内交通费', '4', 40),
    ('expense_flow_type', '通讯费', '5', 50),
    ('expense_flow_type', '采购付款', '6', 60),
    ('expense_flow_type', '其他', '7', 70),
    ('loan_method', '现金', '1', 10),
    ('loan_method', '银行汇款', '2', 20),
    ('loan_method', '其他', '3', 30),
    ('pay_method', '银行卡', '1', 10),
    ('pay_method', '现金', '2', 20),
    ('pay_method', '汇票', '3', 30),
    ('pay_method', '电汇', '4', 40),
    ('pay_method', '贷记', '5', 50),
    ('pay_method', '支票', '6', 60),
    ('pay_method', '其他', '7', 70),
    ('inv_head_type', '企业单位', '1', 10),
    ('inv_head_type', '个人·非企业单位', '2', 20)
) AS t(dict_type, dict_label, dict_value, dict_sort)
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data d
                   WHERE d.dict_type = t.dict_type AND d.dict_label = t.dict_label
                     AND d.deleted = FALSE);

-- ──── 段二: 演示标签 + seed_apr02 绑定 (照 V237 形状) ────

INSERT INTO hros_employee_label (label_name, disabled, employee_number)
SELECT '财务特批组', false, 0
WHERE NOT EXISTS (SELECT 1 FROM hros_employee_label
                   WHERE label_name = '财务特批组' AND deleted = FALSE);

INSERT INTO hros_employee_label (label_name, disabled, employee_number)
SELECT '付款特批组', false, 0
WHERE NOT EXISTS (SELECT 1 FROM hros_employee_label
                   WHERE label_name = '付款特批组' AND deleted = FALSE);

INSERT INTO hros_emp_label_rel (label_id, employee_id)
SELECT l.id, e.id
  FROM hros_employee_label l
  JOIN hros_employee e ON e.deleted = FALSE AND e.sys_user_id =
       (SELECT id FROM sys_user WHERE username = 'seed_apr02')
 WHERE l.label_name IN ('财务特批组', '付款特批组') AND l.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM hros_emp_label_rel r
                    WHERE r.label_id = l.id AND r.employee_id = e.id AND r.deleted = FALSE);

-- ──── 段三: 模板五行 (控件组合照原站口径, 发票/采购 lines 降级顶层平铺) ────

INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
SELECT 2110, '费用', '费用流程: 纯审批备案 (刀4 财务新录)', TRUE, NULL, FALSE,
  '{"controls":["dictPick","amount","date","note","attach"],
    "meta":{
      "dictPick":{"name":"费用类型","required":true,"dictType":"expense_flow_type"},

      "amount":{"name":"费用金额","required":true},
      "date":{"name":"发生日期","required":true},
      "note":{"name":"备注"},
      "attach":{"name":"费用凭证"}}}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type
                   WHERE form_type = 2110 AND deleted = FALSE);

INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
SELECT 2111, '借款', '借款流程: 自选审批+自选抄送 (刀4 财务新录)', TRUE, NULL, FALSE,
  '{"controls":["amount","date","date#2","dictPick","text","text#2","text#3","text#4","note","attach"],
    "meta":{

      "amount":{"name":"借款金额","required":true},
      "date":{"name":"借款日期","required":true},
      "date#2":{"name":"归还日期","required":true},
      "dictPick":{"name":"借款方式","required":true,"dictType":"loan_method"},
      "text":{"name":"收款人姓名","required":true},
      "text#2":{"name":"收款人手机号","required":true},
      "text#3":{"name":"开户行"},
      "text#4":{"name":"银行账户"},
      "note":{"name":"备注"},
      "attach":{"name":"附件"}}}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type
                   WHERE form_type = 2111 AND deleted = FALSE);

INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
SELECT 2112, '付款', '付款流程: 纯审批备案不入付款池 (刀4 财务新录)', TRUE, NULL, FALSE,
  '{"controls":["amount","dictPick","date","text","text#2","text#3","note","attach"],
    "meta":{

      "amount":{"name":"付款金额","required":true},
      "dictPick":{"name":"付款方式","required":true,"dictType":"pay_method"},
      "date":{"name":"付款日期","required":true},
      "text":{"name":"收款人全称","required":true},
      "text#2":{"name":"银行账号","required":true},
      "text#3":{"name":"开户行","required":true},
      "note":{"name":"备注说明"},
      "attach":{"name":"附件"}}}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type
                   WHERE form_type = 2112 AND deleted = FALSE);

INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
SELECT 2113, '发票开具', '发票开具流程: 纯录入不接 /ar, 明细降级顶层平铺 (刀4 财务新录)', TRUE, NULL, FALSE,
  '{"controls":["coAccount","dictPick","text","text#2","text#3","text#4","text#5","textarea","amount","attach","note"],
    "meta":{
      "coAccount":{"name":"购方主体","required":true},
      "dictPick":{"name":"抬头类型","required":true,"dictType":"inv_head_type"},
      "text":{"name":"发票抬头","required":true},
      "text#2":{"name":"税号"},
      "text#3":{"name":"电话号码"},
      "text#4":{"name":"开户银行"},
      "text#5":{"name":"银行账户"},
      "textarea":{"name":"单位地址"},
      "amount":{"name":"开票金额","required":true},
      "attach":{"name":"附件"},
      "note":{"name":"备注"}}}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type
                   WHERE form_type = 2113 AND deleted = FALSE);

INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
SELECT 2114, '采购', '采购流程: 纯审批备案, 明细降级平铺 (型号规格并入物品名称列, 刀4 财务新录)', TRUE, NULL, FALSE,
  '{"controls":["date","text","number","amount","note","attach"],
    "meta":{

      "date":{"name":"期望交付日期","required":true},
      "text":{"name":"物品名称（含型号规格）","required":true},
      "number":{"name":"数量","required":true},
      "amount":{"name":"金额","required":true},
      "note":{"name":"备注"},
      "attach":{"name":"报价单/比价材料"}}}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type
                   WHERE form_type = 2114 AND deleted = FALSE);

-- ──── 段四: 流程五行 (审批三人组占位 seed_apr01~03, 真实名单上线前画布改) ────

INSERT INTO hros_approval_flow_def (form_type, name, tree,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2110, '费用默认审批-金额与特批分支',
  jsonb_build_array(
    jsonb_build_object(
      'kind', 'branch',
      'branches', jsonb_build_array(
        jsonb_build_object(
          'name', '费用金额>500',
          'priority', 1,
          'conditions', jsonb_build_array(jsonb_build_object(
            'dim', 'amount', 'op', 1, 'values', '[]'::jsonb, 'value', 500)),
          'nodes', jsonb_build_array(jsonb_build_object(
            'kind', 'approver', 'mode', 'sequence', 'source', 'members',
            'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text, u3.id::text)
                          FROM sys_user u1, sys_user u2, sys_user u3
                         WHERE u1.username = 'seed_apr01' AND u2.username = 'seed_apr02'
                           AND u3.username = 'seed_apr03')))),
        jsonb_build_object(
          'name', '财务特批组',
          'priority', 2,
          'conditions', jsonb_build_array(jsonb_build_object(
            'dim', 'empTag',
            'values', (SELECT jsonb_build_array(l.id::text) FROM hros_employee_label l
                        WHERE l.label_name = '财务特批组' AND l.deleted = FALSE))),
          'nodes', jsonb_build_array(jsonb_build_object(
            'kind', 'approver', 'mode', 'all', 'source', 'members',
            'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text, u3.id::text)
                          FROM sys_user u1, sys_user u2, sys_user u3
                         WHERE u1.username = 'seed_apr01' AND u2.username = 'seed_apr02'
                           AND u3.username = 'seed_apr03'))))),
      'defaultNodes', jsonb_build_array(jsonb_build_object(
        'kind', 'approver', 'mode', 'sequence', 'source', 'members',
        'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text, u3.id::text)
                      FROM sys_user u1, sys_user u2, sys_user u3
                     WHERE u1.username = 'seed_apr01' AND u2.username = 'seed_apr02'
                       AND u3.username = 'seed_apr03')))),
    jsonb_build_object(
      'kind', 'cc', 'source', 'members',
      'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text, u3.id::text)
                    FROM sys_user u1, sys_user u2, sys_user u3
                   WHERE u1.username = 'seed_apr01' AND u2.username = 'seed_apr02'
                     AND u3.username = 'seed_apr03'))
  ),
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2110 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2111, '借款默认审批-申请人自选',
  jsonb_build_array(
    jsonb_build_object(
      'kind', 'approver', 'mode', 'sequence', 'source', 'applicant_choice', 'userIds', '[]'::jsonb)
  ),
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2111 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2112, '付款默认审批-特批与金额分支',
  jsonb_build_array(
    jsonb_build_object(
      'kind', 'branch',
      'branches', jsonb_build_array(
        jsonb_build_object(
          'name', '付款特批组',
          'priority', 1,
          'conditions', jsonb_build_array(jsonb_build_object(
            'dim', 'empTag',
            'values', (SELECT jsonb_build_array(l.id::text) FROM hros_employee_label l
                        WHERE l.label_name = '付款特批组' AND l.deleted = FALSE))),
          'nodes', jsonb_build_array(jsonb_build_object(
            'kind', 'approver', 'mode', 'all', 'source', 'members',
            'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text, u3.id::text)
                          FROM sys_user u1, sys_user u2, sys_user u3
                         WHERE u1.username = 'seed_apr01' AND u2.username = 'seed_apr02'
                           AND u3.username = 'seed_apr03')))),
        jsonb_build_object(
          'name', '付款金额>500',
          'priority', 2,
          'conditions', jsonb_build_array(jsonb_build_object(
            'dim', 'amount', 'op', 1, 'values', '[]'::jsonb, 'value', 500)),
          'nodes', jsonb_build_array(jsonb_build_object(
            'kind', 'approver', 'mode', 'sequence', 'source', 'members',
            'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text, u3.id::text)
                          FROM sys_user u1, sys_user u2, sys_user u3
                         WHERE u1.username = 'seed_apr01' AND u2.username = 'seed_apr02'
                           AND u3.username = 'seed_apr03'))))),
      'defaultNodes', jsonb_build_array(jsonb_build_object(
        'kind', 'approver', 'mode', 'sequence', 'source', 'members',
        'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text, u3.id::text)
                      FROM sys_user u1, sys_user u2, sys_user u3
                     WHERE u1.username = 'seed_apr01' AND u2.username = 'seed_apr02'
                       AND u3.username = 'seed_apr03')))),
    jsonb_build_object(
      'kind', 'cc', 'source', 'members',
      'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text, u3.id::text)
                    FROM sys_user u1, sys_user u2, sys_user u3
                   WHERE u1.username = 'seed_apr01' AND u2.username = 'seed_apr02'
                     AND u3.username = 'seed_apr03'))
  ),
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2112 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2113, '发票开具默认审批-指定加自选抄送',
  jsonb_build_array(
    jsonb_build_object(
      'kind', 'approver', 'mode', 'sequence', 'source', 'members',
      'userIds', (SELECT jsonb_build_array(u.id::text) FROM sys_user u
                   WHERE u.username = 'seed_apr01')),
    jsonb_build_object(
      'kind', 'cc', 'source', 'members',
      'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text)
                    FROM sys_user u1, sys_user u2
                   WHERE u1.username = 'seed_apr01' AND u2.username = 'seed_apr02'))
  ),
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2113 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2114, '采购默认审批-申请人自选或签',
  jsonb_build_array(
    jsonb_build_object(
      'kind', 'approver', 'mode', 'any', 'source', 'applicant_choice', 'userIds', '[]'::jsonb)
  ),
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2114 AND deleted = FALSE);
