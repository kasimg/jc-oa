-- =====================================================================
-- V327__master_data_delete.sql — 主数据删除申请 (客户/项目/供应商) — 2026-12-21
--   依据 docs/任务计划-主数据删除-2026-12-21.md §3.3:
--     * 3 个 act 权限点: act:customer.delete / act:project.delete / act:supplier.delete,
--       挂各自 page: 节点, 默认授予 admin / business / bdirector;
--     * 统一审批自定义表单 form_type=2130「主数据删除申请」
--       (控件: 对象类型/对象主键/对象名称/删除原因; apply_hidden=TRUE = 发起清单隐藏,
--        只走三域 detail 页 delete-apply 受控入口; preset=FALSE, retired=FALSE 设计器可见);
--     * 默认流程 def_kind=1: 单节点 审批人 = 角色 bdirector (source=role, mode=any 任一商务总监);
--     * sys_role_menu + 载体 points 双轨同批; 幂等只增 (照 V320 形态);
--     * 与 server/db/seed/auth.sql §18 同值 (Flyway-only 生产只跑迁移, 种子重放终态一致)。
-- =====================================================================

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '申请删除客户', 2, 'act:customer.delete', 0 FROM sys_menu p
 WHERE p.perms = 'page:customer' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:customer.delete');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '申请删除项目', 2, 'act:project.delete', 0 FROM sys_menu p
 WHERE p.perms = 'page:project' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:project.delete');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '申请删除供应商', 2, 'act:supplier.delete', 0 FROM sys_menu p
 WHERE p.perms = 'page:supplier' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:supplier.delete');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r
  JOIN (VALUES
      ('admin', 'act:customer.delete'), ('business', 'act:customer.delete'), ('bdirector', 'act:customer.delete'),
      ('admin', 'act:project.delete'), ('business', 'act:project.delete'), ('bdirector', 'act:project.delete'),
      ('admin', 'act:supplier.delete'), ('business', 'act:supplier.delete'), ('bdirector', 'act:supplier.delete')
  ) AS g(role_key, perms) ON r.role_key = g.role_key AND r.deleted = FALSE
  JOIN sys_menu m ON m.perms = g.perms
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:customer.delete","act:project.delete","act:supplier.delete"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key IN ('admin', 'business', 'bdirector')
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:customer.delete","act:project.delete","act:supplier.delete"]'::jsonb;

-- 统一删除审批表单: 4 控件键与 MasterDeleteSupport 常量逐字一致; apply_hidden=TRUE
-- 让通用 /api/approval/form/apply 直投被 APR-1134 拒 (受控入口走 ApprovalApplyWriteService)。
INSERT INTO hros_approval_custom_type
  (form_type, name, remark, enabled, component, preset, ext, apply_hidden, retired)
SELECT 2130, '主数据删除申请', '客户/项目/供应商删除申请: 商务总监审批通过后执行逻辑删除',
  TRUE, NULL, FALSE,
  '{"controls":["text","text#2","text#3","textarea"],
    "meta":{
      "text":{"name":"对象类型","required":true},
      "text#2":{"name":"对象主键","required":true},
      "text#3":{"name":"对象名称","required":true},
      "textarea":{"name":"删除原因","required":true}}}'::jsonb,
  TRUE, FALSE
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type WHERE form_type = 2130 AND deleted = FALSE);

-- 默认流程: 单节点 审批人=角色 bdirector (mode=any: 任一商务总监通过即过); 角色账号提交时现查展开
INSERT INTO hros_approval_flow_def
  (form_type, name, tree, dedup_mode, empty_node_mode, enabled)
SELECT 2130, '主数据删除申请默认审批',
  jsonb_build_array(
    jsonb_build_object(
      'kind', 'approver',
      'mode', 'any',
      'source', 'role',
      'roleKeys', jsonb_build_array('bdirector'))),
  1, 1, TRUE
WHERE NOT EXISTS (
  SELECT 1 FROM hros_approval_flow_def
   WHERE form_type = 2130 AND def_kind = 1 AND deleted = FALSE);