-- =====================================================================
-- V216__personnel_flow_seed.sql — 人事转正/离职默认审批链播种 (审批完结联动刀)
--   口径: 转正照仓内文字模板 TPL-REG (web/docs/dom/flow-tables.json) 三节点 =
--   部门负责人评价 → 人事复核 → 总经理审批; 离职照 TPL-LEAVEJOB = 交接人确认 →
--   IT 资产回收 → 人事确认。演示环境「人事/总经理/IT/交接人」无独立组织角色,
--   复审/终审节点统一 members 演示三人组 (seed_apr01~03), 上线后管理员在画布
--   自行改绑 (照 V210 请假链先例); 无条件分支 = 顶层纯叶序列, 首节点 dept_leader
--   无负责人时 empty_node_mode=2 跳过。人事侧发起/审批中心发起均自动走此链
--   (flowdef 优先)。幂等: 该型已有定义 (含管理员自改) 不覆盖。
-- =====================================================================

INSERT INTO hros_approval_flow_def (form_type, name, tree, scope_kind, scope_values,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 2, '转正默认审批-负责人评价两级复核',
  jsonb_build_array(
    jsonb_build_object('kind', 'approver', 'mode', 'sequence', 'source', 'dept_leader',
      'userIds', '[]'::jsonb),
    jsonb_build_object('kind', 'approver', 'mode', 'sequence', 'source', 'members',
      'userIds', (SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb)
                    FROM sys_user u
                   WHERE u.username IN ('seed_apr01', 'seed_apr02', 'seed_apr03'))),
    jsonb_build_object('kind', 'approver', 'mode', 'sequence', 'source', 'members',
      'userIds', (SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb)
                    FROM sys_user u
                   WHERE u.username IN ('seed_apr01', 'seed_apr02', 'seed_apr03')))
  ),
  1, '[]'::jsonb, 1, 2, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def WHERE form_type = 2 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree, scope_kind, scope_values,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 3, '离职默认审批-交接确认两道复核',
  jsonb_build_array(
    jsonb_build_object('kind', 'approver', 'mode', 'sequence', 'source', 'dept_leader',
      'userIds', '[]'::jsonb),
    jsonb_build_object('kind', 'approver', 'mode', 'sequence', 'source', 'members',
      'userIds', (SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb)
                    FROM sys_user u
                   WHERE u.username IN ('seed_apr01', 'seed_apr02', 'seed_apr03'))),
    jsonb_build_object('kind', 'approver', 'mode', 'sequence', 'source', 'members',
      'userIds', (SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb)
                    FROM sys_user u
                   WHERE u.username IN ('seed_apr01', 'seed_apr02', 'seed_apr03')))
  ),
  1, '[]'::jsonb, 1, 2, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def WHERE form_type = 3 AND deleted = FALSE);
