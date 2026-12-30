-- =====================================================================
-- V210__approval_leave_flow_seed.sql — 请假型流程定义种子 (配给刀③)
--   政策: 天数 [1,3] → 部门负责人; (3,) → 部门负责人初审 + 总经办复审 (自定义流程体现)。
--   落地 = 请假内置型 (form_type 9) 一条画布定义: durationDays 天数维分支 (配给刀③新增,
--   小时阈值跨班次失真, 天数维政策口径) + defaultNodes 复审链。
--   总经办节点 = members 演示三人组 (seed_apr01~03), 上线前人事在画布自行改绑;
--   empty_node_mode=2 跳过空节点 (无部门负责人的申请人落到总经办复审兜底)。
--   幂等: 该型已有定义 (含人事自改) 不覆盖。
-- =====================================================================

INSERT INTO hros_approval_flow_def (form_type, name, tree, scope_kind, scope_values,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 9, '请假默认审批-按天数分支',
  jsonb_build_array(
    jsonb_build_object(
      'kind', 'branch',
      'branches', jsonb_build_array(
        jsonb_build_object(
          'name', '3天及以内-部门负责人',
          'priority', 1,
          'conditions', jsonb_build_array(jsonb_build_object(
            'dim', 'durationDays', 'op', 6, 'values', '[]'::jsonb, 'value', 1, 'value2', 3)),
          'nodes', jsonb_build_array(jsonb_build_object(
            'kind', 'approver', 'mode', 'sequence', 'source', 'dept_leader', 'userIds', '[]'::jsonb)))),
      'defaultNodes', jsonb_build_array(
        jsonb_build_object('kind', 'approver', 'mode', 'sequence', 'source', 'dept_leader',
          'userIds', '[]'::jsonb),
        jsonb_build_object('kind', 'approver', 'mode', 'sequence', 'source', 'members',
          'userIds', (SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb)
                        FROM sys_user u
                       WHERE u.username IN ('seed_apr01', 'seed_apr02', 'seed_apr03')))))
  ),
  1, '[]'::jsonb, 1, 2, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def WHERE form_type = 9 AND deleted = FALSE);
