-- =====================================================================
-- db/reseed/approval-realignment.sql — V241 流转重配种入行幂等补缺 (集成测试用)
--   背景: 10 型定义被「密闭夹具」类清场后, FlowRealignmentFlowTest (钉 V241 种入
--   形状) 同 fork 后跑即红 —— 受害类例前自播种 (55559be0 ReimEngine 先例)。
--   正文 = V241 迁移拷贝, 差一处: scope_kind/scope_values 两列已随 V265 DROP,
--   INSERT 列清单同步裁剪 (四行均全员); 其余 (段一标签/段二 UPDATE 形状守卫/
--   段三 INSERT 均幂等, ScriptUtils 整体执行安全: 无块结构) 照旧。
--   装载: FlowRealignmentFlowTest @BeforeEach。
-- =====================================================================

-- =====================================================================
-- V241__approval_realignment_seed.sql — 刀6 内置流程重配 + 对齐标签 (原站 22 条收官刀)
--   生成器产物 (正典 branch 形状 V210 同构: 顶层单 branch 元素, branches[] 各带
--   name/priority/conditions/nodes, defaultNodes 兜底; jsonb_build_object 递归
--   构建程序配平括号)。标签四枚折 empTag 维; 集合子查询 jsonb_agg 表达式直构。
--   重配 2/3 UPDATE 形状守卫 (首节点 dept_leader 且三节点 = V216 种子形状才覆盖,
--   管理员自改跳过); 新配 10~13 INSERT 首配; 自选抄送走请求级通道 (mergeCc 闸
--   APR-1072 刀4 先例); 40/43 不动。幂等。
-- =====================================================================

-- ── 段一: 对齐标签四枚 + 绑桩 ──
INSERT INTO hros_employee_label (label_name, disabled, employee_number)
SELECT t.label_name, FALSE, 0
FROM (VALUES ('常州嘉创知源'), ('员工组'), ('运营组长组'), ('运营特批组')) AS t(label_name)
WHERE NOT EXISTS (SELECT 1 FROM hros_employee_label l
                   WHERE l.label_name = t.label_name AND l.deleted = FALSE);

INSERT INTO hros_emp_label_rel (label_id, employee_id)
SELECT l.id, e.id
  FROM hros_employee_label l
  JOIN hros_employee e ON e.deleted = FALSE AND e.sys_user_id =
       (SELECT id FROM sys_user WHERE username = 'seed_apr02')
 WHERE l.label_name = '常州嘉创知源' AND l.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM hros_emp_label_rel r
                    WHERE r.label_id = l.id AND r.employee_id = e.id AND r.deleted = FALSE);

INSERT INTO hros_emp_label_rel (label_id, employee_id)
SELECT l.id, e.id
  FROM hros_employee_label l
  JOIN hros_employee e ON e.deleted = FALSE AND e.sys_user_id =
       (SELECT id FROM sys_user WHERE username = 'seed_apr03')
 WHERE l.label_name = '员工组' AND l.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM hros_emp_label_rel r
                    WHERE r.label_id = l.id AND r.employee_id = e.id AND r.deleted = FALSE);

INSERT INTO hros_emp_label_rel (label_id, employee_id)
SELECT l.id, e.id
  FROM hros_employee_label l
  JOIN hros_employee e ON e.deleted = FALSE AND e.sys_user_id =
       (SELECT id FROM sys_user WHERE username = 'seed_apr01')
 WHERE l.label_name IN ('运营组长组', '运营特批组') AND l.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM hros_emp_label_rel r
                    WHERE r.label_id = l.id AND r.employee_id = e.id AND r.deleted = FALSE);

-- ── 段二: 重配转正2/离职3 (UPDATE 形状守卫: V216 种子形状才覆盖) ──

UPDATE hros_approval_flow_def
   SET name = '转正默认审批-申请人自选依次',
       tree = jsonb_build_array(
jsonb_build_object(
      'kind',
'approver',
      'mode',
'sequence',
      'source',
'applicant_choice',
      'userIds',
'[]'::jsonb
    )
  ),
       updated_at = now()
 WHERE form_type = 2 AND deleted = FALSE
   AND jsonb_array_length(tree) = 3
   AND tree->0->>'source' = 'dept_leader'
;

UPDATE hros_approval_flow_def
   SET name = '离职默认审批-常州线自选-其余线自选',
       tree = jsonb_build_array(
jsonb_build_object(
      'kind',
'branch',
      'branches',
jsonb_build_array(
jsonb_build_object(
            'name',
'常州线',
            'priority',
1,
            'conditions',
jsonb_build_array(
jsonb_build_object(
                  'dim',
'empTag',
                  'op',
NULL,
                  'values',
(SELECT coalesce(jsonb_agg(l.id::text), '[]'::jsonb) FROM hros_employee_label l WHERE l.label_name = '常州嘉创知源' AND l.deleted = FALSE),
                  'value',
NULL,
                  'value2',
NULL
                )
              ),
            'nodes',
jsonb_build_array(
jsonb_build_object(
                  'kind',
'approver',
                  'mode',
'sequence',
                  'source',
'applicant_choice',
                  'userIds',
'[]'::jsonb
                ),
jsonb_build_object(
                  'kind',
'cc',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01'))
                )
              )
          )
        ),
      'defaultNodes',
jsonb_build_array(
jsonb_build_object(
            'kind',
'approver',
            'mode',
'sequence',
            'source',
'applicant_choice',
            'userIds',
'[]'::jsonb
          ),
jsonb_build_object(
            'kind',
'cc',
            'source',
'members',
            'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01','seed_apr02','seed_apr03'))
          )
        )
    )
  ),
       updated_at = now()
 WHERE form_type = 3 AND deleted = FALSE
   AND jsonb_array_length(tree) = 3
   AND tree->0->>'source' = 'dept_leader'
;


-- ── 段三: 新配公出10/出差11/加班12/补卡13 ──

INSERT INTO hros_approval_flow_def (form_type, name, tree,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 10, '公出默认审批-常州线自选-其余线自选',
  jsonb_build_array(
jsonb_build_object(
      'kind',
'branch',
      'branches',
jsonb_build_array(
jsonb_build_object(
            'name',
'常州线',
            'priority',
1,
            'conditions',
jsonb_build_array(
jsonb_build_object(
                  'dim',
'empTag',
                  'op',
NULL,
                  'values',
(SELECT coalesce(jsonb_agg(l.id::text), '[]'::jsonb) FROM hros_employee_label l WHERE l.label_name = '常州嘉创知源' AND l.deleted = FALSE),
                  'value',
NULL,
                  'value2',
NULL
                )
              ),
            'nodes',
jsonb_build_array(
jsonb_build_object(
                  'kind',
'approver',
                  'mode',
'sequence',
                  'source',
'applicant_choice',
                  'userIds',
'[]'::jsonb
                ),
jsonb_build_object(
                  'kind',
'cc',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01'))
                )
              )
          )
        ),
      'defaultNodes',
jsonb_build_array(
jsonb_build_object(
            'kind',
'approver',
            'mode',
'sequence',
            'source',
'applicant_choice',
            'userIds',
'[]'::jsonb
          ),
jsonb_build_object(
            'kind',
'cc',
            'source',
'members',
            'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01','seed_apr02','seed_apr03'))
          )
        )
    )
  ),
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def WHERE form_type = 10 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 11, '出差默认审批-员工组会签-常州线自选-其余线自选',
  jsonb_build_array(
jsonb_build_object(
      'kind',
'branch',
      'branches',
jsonb_build_array(
jsonb_build_object(
            'name',
'员工组会签',
            'priority',
1,
            'conditions',
jsonb_build_array(
jsonb_build_object(
                  'dim',
'empTag',
                  'op',
NULL,
                  'values',
(SELECT coalesce(jsonb_agg(l.id::text), '[]'::jsonb) FROM hros_employee_label l WHERE l.label_name = '员工组' AND l.deleted = FALSE),
                  'value',
NULL,
                  'value2',
NULL
                )
              ),
            'nodes',
jsonb_build_array(
jsonb_build_object(
                  'kind',
'approver',
                  'mode',
'all',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01','seed_apr02','seed_apr03'))
                ),
jsonb_build_object(
                  'kind',
'cc',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01','seed_apr02','seed_apr03'))
                )
              )
          ),
jsonb_build_object(
            'name',
'常州线',
            'priority',
2,
            'conditions',
jsonb_build_array(
jsonb_build_object(
                  'dim',
'empTag',
                  'op',
NULL,
                  'values',
(SELECT coalesce(jsonb_agg(l.id::text), '[]'::jsonb) FROM hros_employee_label l WHERE l.label_name = '常州嘉创知源' AND l.deleted = FALSE),
                  'value',
NULL,
                  'value2',
NULL
                )
              ),
            'nodes',
jsonb_build_array(
jsonb_build_object(
                  'kind',
'approver',
                  'mode',
'sequence',
                  'source',
'applicant_choice',
                  'userIds',
'[]'::jsonb
                ),
jsonb_build_object(
                  'kind',
'cc',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01'))
                )
              )
          )
        ),
      'defaultNodes',
jsonb_build_array(
jsonb_build_object(
            'kind',
'approver',
            'mode',
'sequence',
            'source',
'applicant_choice',
            'userIds',
'[]'::jsonb
          ),
jsonb_build_object(
            'kind',
'cc',
            'source',
'members',
            'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01','seed_apr02','seed_apr03'))
          )
        )
    )
  ),
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def WHERE form_type = 11 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 12, '加班默认审批-四分支(嵌套拍平为条件组合)',
  jsonb_build_array(
jsonb_build_object(
      'kind',
'branch',
      'branches',
jsonb_build_array(
jsonb_build_object(
            'name',
'员工组-组长或签加复核会签',
            'priority',
1,
            'conditions',
jsonb_build_array(
jsonb_build_object(
                  'dim',
'empTag',
                  'op',
NULL,
                  'values',
(SELECT coalesce(jsonb_agg(l.id::text), '[]'::jsonb) FROM hros_employee_label l WHERE l.label_name = '员工组' AND l.deleted = FALSE),
                  'value',
NULL,
                  'value2',
NULL
                )
              ),
            'nodes',
jsonb_build_array(
jsonb_build_object(
                  'kind',
'approver',
                  'mode',
'any',
                  'source',
'tag',
                  'userIds',
'[]'::jsonb,
                  'tagIds',
(SELECT coalesce(jsonb_agg(l.id::text), '[]'::jsonb) FROM hros_employee_label l WHERE l.label_name = '员工组' AND l.deleted = FALSE)
                ),
jsonb_build_object(
                  'kind',
'approver',
                  'mode',
'all',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01','seed_apr02'))
                ),
jsonb_build_object(
                  'kind',
'cc',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01','seed_apr02','seed_apr03'))
                )
              )
          ),
jsonb_build_object(
            'name',
'常州线-运营特批序签',
            'priority',
2,
            'conditions',
jsonb_build_array(
jsonb_build_object(
                  'dim',
'empTag',
                  'op',
NULL,
                  'values',
(SELECT coalesce(jsonb_agg(l.id::text), '[]'::jsonb) FROM hros_employee_label l WHERE l.label_name = '常州嘉创知源' AND l.deleted = FALSE),
                  'value',
NULL,
                  'value2',
NULL
                ),
jsonb_build_object(
                  'dim',
'empTag',
                  'op',
NULL,
                  'values',
(SELECT coalesce(jsonb_agg(l.id::text), '[]'::jsonb) FROM hros_employee_label l WHERE l.label_name = '运营特批组' AND l.deleted = FALSE),
                  'value',
NULL,
                  'value2',
NULL
                )
              ),
            'nodes',
jsonb_build_array(
jsonb_build_object(
                  'kind',
'approver',
                  'mode',
'sequence',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01','seed_apr02'))
                ),
jsonb_build_object(
                  'kind',
'cc',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01'))
                )
              )
          ),
jsonb_build_object(
            'name',
'常州线-或签加指定',
            'priority',
3,
            'conditions',
jsonb_build_array(
jsonb_build_object(
                  'dim',
'empTag',
                  'op',
NULL,
                  'values',
(SELECT coalesce(jsonb_agg(l.id::text), '[]'::jsonb) FROM hros_employee_label l WHERE l.label_name = '常州嘉创知源' AND l.deleted = FALSE),
                  'value',
NULL,
                  'value2',
NULL
                )
              ),
            'nodes',
jsonb_build_array(
jsonb_build_object(
                  'kind',
'approver',
                  'mode',
'any',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01','seed_apr02','seed_apr03'))
                ),
jsonb_build_object(
                  'kind',
'approver',
                  'mode',
'sequence',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr03'))
                ),
jsonb_build_object(
                  'kind',
'cc',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01'))
                )
              )
          ),
jsonb_build_object(
            'name',
'运营组长组-会签',
            'priority',
4,
            'conditions',
jsonb_build_array(
jsonb_build_object(
                  'dim',
'empTag',
                  'op',
NULL,
                  'values',
(SELECT coalesce(jsonb_agg(l.id::text), '[]'::jsonb) FROM hros_employee_label l WHERE l.label_name = '运营组长组' AND l.deleted = FALSE),
                  'value',
NULL,
                  'value2',
NULL
                )
              ),
            'nodes',
jsonb_build_array(
jsonb_build_object(
                  'kind',
'approver',
                  'mode',
'all',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01','seed_apr02'))
                ),
jsonb_build_object(
                  'kind',
'cc',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr02','seed_apr01','seed_apr03'))
                )
              )
          )
        ),
      'defaultNodes',
jsonb_build_array(
jsonb_build_object(
            'kind',
'approver',
            'mode',
'sequence',
            'source',
'applicant_choice',
            'userIds',
'[]'::jsonb
          ),
jsonb_build_object(
            'kind',
'cc',
            'source',
'members',
            'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01','seed_apr02','seed_apr03'))
          )
        )
    )
  ),
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def WHERE form_type = 12 AND deleted = FALSE);

INSERT INTO hros_approval_flow_def (form_type, name, tree,
                                    dedup_mode, empty_node_mode, enabled)
SELECT 13, '补卡默认审批-常州线指定-其余线或签',
  jsonb_build_array(
jsonb_build_object(
      'kind',
'branch',
      'branches',
jsonb_build_array(
jsonb_build_object(
            'name',
'常州线',
            'priority',
1,
            'conditions',
jsonb_build_array(
jsonb_build_object(
                  'dim',
'empTag',
                  'op',
NULL,
                  'values',
(SELECT coalesce(jsonb_agg(l.id::text), '[]'::jsonb) FROM hros_employee_label l WHERE l.label_name = '常州嘉创知源' AND l.deleted = FALSE),
                  'value',
NULL,
                  'value2',
NULL
                )
              ),
            'nodes',
jsonb_build_array(
jsonb_build_object(
                  'kind',
'approver',
                  'mode',
'sequence',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01'))
                ),
jsonb_build_object(
                  'kind',
'cc',
                  'source',
'members',
                  'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01'))
                )
              )
          )
        ),
      'defaultNodes',
jsonb_build_array(
jsonb_build_object(
            'kind',
'approver',
            'mode',
'any',
            'source',
'members',
            'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01','seed_apr02','seed_apr03'))
          ),
jsonb_build_object(
            'kind',
'cc',
            'source',
'members',
            'userIds',
(SELECT coalesce(jsonb_agg(u.id::text), '[]'::jsonb) FROM sys_user u WHERE u.username IN ('seed_apr01','seed_apr02','seed_apr03'))
          )
        )
    )
  ),
  1, 1, TRUE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def WHERE form_type = 13 AND deleted = FALSE);
