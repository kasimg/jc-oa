-- =====================================================================
-- V240__admin_hr_flows_seed.sql — 行政+人事七条审批流程新录 (刀5 纯 seed 刀):
--   * 段一 sys_dict 三套: recruit_priority / seal_type / vehicle_type, dict_value
--     落码 1..n 照 V239 形状 (dictPick 值存选项文本快照);
--   * 段二 hros_approval_custom_type 七行 (form_type 2120~2126, 纯备案零回写):
--     ext.meta 按实例 id 索引照 V239 (首例=类型键, 续例=类型键#n)。引擎能力边界
--     四处 (子 agent 实证, 原站口径折算):
--       1) member/dept 值 = 单个未删 id 字符串 (ApprovalCtrlBindingGate.exists
--          parseOrNull 单值闸, CSV 多选解析失败即拒) —— 招聘 2120 原站「申请人
--          多选」拆单选, 选填;
--       2) 用章/用车原站「用印事由/用车事由」textarea 去 —— 引擎 reason 段承担
--          (申请事由后端必填, 照 V239 双「申请事由」缺陷先例);
--       3) 时刻级控件引擎无 (date 只到日级) —— 用车 2123 原站「开始/结束时间」
--          降级日期对 + 「用车时长」文本表达;
--       4) 合同 2125 树内 cc 不放 applicant_choice (mergeCc 空队列闸 APR-1072)
--          —— 自选抄送走发起请求 ccUserIds 既有通道 (appendSelfCc 链尾留痕)。
--     另: 招聘 2120 原站「期望到岗日期」date#2 单实例规范化裸键 date (照 V239
--     采购 text#2→text 先例); 图书借还 2124 附件 required:true 原站必填。
--   * 段三 hros_approval_flow_def 七行 (def_kind 默认 1, 列清单照 V238): 树键照
--     引擎枚举 (kind approver/cc · mode sequence/any/all · source members/
--     applicant_choice; cc 节点免 mode); 绩效 2121 scope_kind=2 指定部门,
--     scope_values = hros_department id 数组 (V164 列口径; scopeHit DEPT 含
--     下级祖先链, 非本部门发起 APR-1094)。
--   幂等: 各段 WHERE NOT EXISTS (运行期人事可改, 种子只补缺)。
-- =====================================================================

-- ──── 段一: 字典三套 ────

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
SELECT '招聘优先程度', 'recruit_priority', 0, '招聘需求流程招聘优先程度'
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_type
                   WHERE dict_type = 'recruit_priority' AND deleted = FALSE);

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
SELECT '印章类型', 'seal_type', 0, '用章流程印章类型'
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_type
                   WHERE dict_type = 'seal_type' AND deleted = FALSE);

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
SELECT '车辆类型', 'vehicle_type', 0, '用车流程车辆类型'
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_type
                   WHERE dict_type = 'vehicle_type' AND deleted = FALSE);

INSERT INTO sys_dict_data (dict_type, dict_label, dict_value, dict_sort)
SELECT t.dict_type, t.dict_label, t.dict_value, t.dict_sort
FROM (VALUES
    ('recruit_priority', '常规招聘', '1', 10),
    ('recruit_priority', '紧急招聘(客户定期)', '2', 20),
    ('recruit_priority', '滞后招聘', '3', 30),
    ('seal_type', '公章', '1', 10),
    ('seal_type', '合同章', '2', 20),
    ('seal_type', '法人章', '3', 30),
    ('seal_type', '财务章', '4', 40),
    ('seal_type', '其他', '5', 50),
    ('vehicle_type', '车型1', '1', 10),
    ('vehicle_type', '车型2', '2', 20),
    ('vehicle_type', '车型3', '3', 30),
    ('vehicle_type', '其他', '4', 40)
) AS t(dict_type, dict_label, dict_value, dict_sort)
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data d
                   WHERE d.dict_type = t.dict_type AND d.dict_label = t.dict_label
                     AND d.deleted = FALSE);

-- ──── 段二: 模板七条 (控件组合照原站口径, 边界折算见文件头) ────

INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
SELECT 2120, '招聘需求', '招聘需求流程: 纯审批备案, member 多选拆单选 (刀5 行政人事新录)', TRUE, NULL, FALSE,
  '{"controls":["dept","member","text","text#2","number","date","dictPick","textarea","attach"],
    "meta":{
      "dept":{"name":"招聘部门","required":true},
      "member":{"name":"申请人"},
      "text":{"name":"入项项目","required":true},
      "text#2":{"name":"招聘岗位","required":true},
      "number":{"name":"拟招聘人数","required":true},
      "date":{"name":"期望到岗日期"},
      "dictPick":{"name":"招聘优先程度","required":true,"dictType":"recruit_priority"},
      "textarea":{"name":"提需原因","required":true},
      "attach":{"name":"附件"}}}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type
                   WHERE form_type = 2120 AND deleted = FALSE);

INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
SELECT 2121, '人事部绩效', '人事部绩效流程: 纯审批备案, 发起范围限技术部 (刀5 行政人事新录)', TRUE, NULL, FALSE,
  '{"controls":["textarea","textarea#2","textarea#3"],
    "meta":{
      "textarea":{"name":"上月面试人数","required":true},
      "textarea#2":{"name":"上月入职人数","required":true},
      "textarea#3":{"name":"上月招聘绩效","required":true}}}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type
                   WHERE form_type = 2121 AND deleted = FALSE);

INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
SELECT 2122, '用章', '用章流程: 纯审批备案, 事由走引擎 reason 段 (刀5 行政人事新录)', TRUE, NULL, FALSE,
  '{"controls":["dictPick","text","number","date","attach"],
    "meta":{
      "dictPick":{"name":"印章类型","required":true,"dictType":"seal_type"},
      "text":{"name":"文件名称","required":true},
      "number":{"name":"文件份数","required":true},
      "date":{"name":"用印日期","required":true},
      "attach":{"name":"附件"}}}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type
                   WHERE form_type = 2122 AND deleted = FALSE);

INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
SELECT 2123, '用车', '用车流程: 纯审批备案, 原站起止时刻降级日期对+时长文本 (刀5 行政人事新录)', TRUE, NULL, FALSE,
  '{"controls":["date","date#2","text","text#2","dictPick"],
    "meta":{
      "date":{"name":"开始日期","required":true},
      "date#2":{"name":"结束日期","required":true},
      "text":{"name":"用车时长","required":true},
      "text#2":{"name":"用车目的地","required":true},
      "dictPick":{"name":"车辆类型","dictType":"vehicle_type"}}}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type
                   WHERE form_type = 2123 AND deleted = FALSE);

INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
SELECT 2124, '图书借还', '图书借还流程: 纯审批备案, 附件必填 (刀5 行政人事新录)', TRUE, NULL, FALSE,
  '{"controls":["text","date","date#2","attach"],
    "meta":{
      "text":{"name":"书籍名称","required":true},
      "date":{"name":"借阅日期","required":true},
      "date#2":{"name":"归还日期","required":true},
      "attach":{"name":"附件","required":true}}}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type
                   WHERE form_type = 2124 AND deleted = FALSE);

INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
SELECT 2125, '合同审批', '合同审批流程: 申请人自选依次审批, 自选抄送走请求级通道 (刀5 行政人事新录)', TRUE, NULL, FALSE,
  '{"controls":["text","text#2","date","text#3","text#4","text#5","text#6","attach"],
    "meta":{
      "text":{"name":"合同名称","required":true},
      "text#2":{"name":"合同编号","required":true},
      "date":{"name":"签约日期","required":true},
      "text#3":{"name":"我方单位名称"},
      "text#4":{"name":"我方负责人"},
      "text#5":{"name":"对方单位名称"},
      "text#6":{"name":"对方负责人"},
      "attach":{"name":"附件"}}}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type
                   WHERE form_type = 2125 AND deleted = FALSE);

INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
SELECT 2126, '绩效方案', '绩效方案流程: 纯审批备案, 两段指定成员依次 (刀5 行政人事新录)', TRUE, NULL, FALSE,
  '{"controls":["text","text#2","text#3","note","attach"],
    "meta":{
      "text":{"name":"项目名称"},
      "text#2":{"name":"作业基地","required":true},
      "text#3":{"name":"客户名称","required":true},
      "note":{"name":"备注"},
      "attach":{"name":"附件"}}}'::jsonb
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type
                   WHERE form_type = 2126 AND deleted = FALSE);

-- ──── 段三: 流程七行 (审批三人组占位 seed_apr01~03, 真实名单上线前画布改) ────

INSERT INTO hros_approval_flow_def (form_type, name, tree, scope_kind, scope_values,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2120, '招聘需求默认审批-指定序签加抄送',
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
  1, '[]'::jsonb, 1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2120 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree, scope_kind, scope_values,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2121, '人事部绩效默认审批-部门范围序签加抄送',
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
  2,
  (SELECT jsonb_build_array(d.id::text) FROM hros_department d
    WHERE d.serial_no = 'SEED-TECH' AND d.deleted = FALSE),
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2121 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree, scope_kind, scope_values,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2122, '用章默认审批-三人序签加抄送',
  jsonb_build_array(
    jsonb_build_object(
      'kind', 'approver', 'mode', 'sequence', 'source', 'members',
      'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text, u3.id::text)
                    FROM sys_user u1, sys_user u2, sys_user u3
                   WHERE u1.username = 'seed_apr01' AND u2.username = 'seed_apr02'
                     AND u3.username = 'seed_apr03')),
    jsonb_build_object(
      'kind', 'cc', 'source', 'members',
      'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text, u3.id::text)
                    FROM sys_user u1, sys_user u2, sys_user u3
                   WHERE u1.username = 'seed_apr02' AND u2.username = 'seed_apr03'
                     AND u3.username = 'seed_apr01'))
  ),
  1, '[]'::jsonb, 1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2122 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree, scope_kind, scope_values,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2123, '用车默认审批-三人会签加抄送',
  jsonb_build_array(
    jsonb_build_object(
      'kind', 'approver', 'mode', 'all', 'source', 'members',
      'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text, u3.id::text)
                    FROM sys_user u1, sys_user u2, sys_user u3
                   WHERE u1.username = 'seed_apr01' AND u2.username = 'seed_apr02'
                     AND u3.username = 'seed_apr03')),
    jsonb_build_object(
      'kind', 'cc', 'source', 'members',
      'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text)
                    FROM sys_user u1, sys_user u2
                   WHERE u1.username = 'seed_apr02' AND u2.username = 'seed_apr01'))
  ),
  1, '[]'::jsonb, 1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2123 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree, scope_kind, scope_values,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2124, '图书借还默认审批-三人或签加抄送',
  jsonb_build_array(
    jsonb_build_object(
      'kind', 'approver', 'mode', 'any', 'source', 'members',
      'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text, u3.id::text)
                    FROM sys_user u1, sys_user u2, sys_user u3
                   WHERE u1.username = 'seed_apr02' AND u2.username = 'seed_apr01'
                     AND u3.username = 'seed_apr03')),
    jsonb_build_object(
      'kind', 'cc', 'source', 'members',
      'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text, u3.id::text)
                    FROM sys_user u1, sys_user u2, sys_user u3
                   WHERE u1.username = 'seed_apr02' AND u2.username = 'seed_apr03'
                     AND u3.username = 'seed_apr01'))
  ),
  1, '[]'::jsonb, 1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2124 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree, scope_kind, scope_values,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2125, '合同审批默认审批-申请人自选依次',
  jsonb_build_array(
    jsonb_build_object(
      'kind', 'approver', 'mode', 'sequence', 'source', 'applicant_choice', 'userIds', '[]'::jsonb)
  ),
  1, '[]'::jsonb, 1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2125 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree, scope_kind, scope_values,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2126, '绩效方案默认审批-两段指定序签加抄送',
  jsonb_build_array(
    jsonb_build_object(
      'kind', 'approver', 'mode', 'sequence', 'source', 'members',
      'userIds', (SELECT jsonb_build_array(u.id::text) FROM sys_user u
                   WHERE u.username = 'seed_apr01')),
    jsonb_build_object(
      'kind', 'approver', 'mode', 'sequence', 'source', 'members',
      'userIds', (SELECT jsonb_build_array(u.id::text) FROM sys_user u
                   WHERE u.username = 'seed_apr02')),
    jsonb_build_object(
      'kind', 'cc', 'source', 'members',
      'userIds', (SELECT jsonb_build_array(u.id::text) FROM sys_user u
                   WHERE u.username = 'seed_apr02'))
  ),
  1, '[]'::jsonb, 1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2126 AND deleted = FALSE);
