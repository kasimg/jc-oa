-- =====================================================================
-- db/reseed/admin-hr-flows.sql — V240 行政+人事七流程种入行幂等补缺 (集成测试用)
--   背景 (2026-11-12 跨类数据污染同债): 8 个审批自定义型测试类 @BeforeEach 清
--   form_type >= 2000 两表, 席卷 V240 种入的 2120~2126 模板行与流程定义
--   (迁移只在建库跑一次) —— 同 fork 先清后跑即 APR-1002。
--   修法照 ReimEngineMigrationFlowTest 先例 (55559be0): 受害类例前照 V240 原文
--   幂等自播种 (WHERE NOT EXISTS 同式)。形状 = V240 种子经 V265 前置转换后:
--   scope_kind/scope_values 两列已 DROP, 2121 发起范围折树内 initiator 条件。
--   装载: AdminHrFlowsLaunchFlowTest @BeforeEach ScriptUtils 全量执行 (幂等)。
-- =====================================================================

-- ──── 段二: 模板七条 (控件组合照原站口径, 边界折算见 V240 文件头) ────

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

INSERT INTO hros_approval_flow_def (form_type, name, tree,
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
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2120 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2121, '人事部绩效默认审批-部门范围序签加抄送',
  -- V265 前置转换同构: 分叉组包住原顶层链, 分支 = 发起人·部门含下级[SEED-TECH],
  -- defaultNodes = 原链副本 (过「分支点必配默认分支」闸)
  jsonb_build_array(jsonb_build_object(
    'kind', 'branch',
    'branches', jsonb_build_array(jsonb_build_object(
      'name', '发起人',
      'priority', 1,
      'conditions', jsonb_build_array(jsonb_build_object(
        'dim', 'initiator', 'initiatorKind', 1,
        'values', (SELECT jsonb_build_array(d.id::text) FROM hros_department d
                    WHERE d.serial_no = 'SEED-TECH' AND d.deleted = FALSE))),
      'nodes', jsonb_build_array(
        jsonb_build_object(
          'kind', 'approver', 'mode', 'sequence', 'source', 'members',
          'userIds', (SELECT jsonb_build_array(u.id::text) FROM sys_user u
                       WHERE u.username = 'seed_apr01')),
        jsonb_build_object(
          'kind', 'cc', 'source', 'members',
          'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text)
                        FROM sys_user u1, sys_user u2
                       WHERE u1.username = 'seed_apr01' AND u2.username = 'seed_apr02'))))),
    'defaultNodes', jsonb_build_array(
      jsonb_build_object(
        'kind', 'approver', 'mode', 'sequence', 'source', 'members',
        'userIds', (SELECT jsonb_build_array(u.id::text) FROM sys_user u
                     WHERE u.username = 'seed_apr01')),
      jsonb_build_object(
        'kind', 'cc', 'source', 'members',
        'userIds', (SELECT jsonb_build_array(u1.id::text, u2.id::text)
                      FROM sys_user u1, sys_user u2
                     WHERE u1.username = 'seed_apr01' AND u2.username = 'seed_apr02'))))),
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2121 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree,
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
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2122 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree,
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
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2123 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree,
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
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2124 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2125, '合同审批默认审批-申请人自选依次',
  jsonb_build_array(
    jsonb_build_object(
      'kind', 'approver', 'mode', 'sequence', 'source', 'applicant_choice', 'userIds', '[]'::jsonb)
  ),
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2125 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree,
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
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def
                   WHERE form_type = 2126 AND deleted = FALSE);
