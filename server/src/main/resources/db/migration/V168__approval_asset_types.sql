-- =====================================================================
-- V166__approval_asset_types.sql — 刀B 资产五单迁 approval:
--   * form_type CHECK 扩 (资产五型 40~44 自研码段, 原站 type_list 无此段);
--     顺手补 100/101/103 (V159 薪酬三型只扩了枚举漏扩 CHECK, 真库发薪酬审批单
--     即违反 V145 约束 —— 潜伏 bug 本刀收口)。
--   * 资产五型各一条单节点行政种子 hros_approval_flow_def (来源 dept_leader,
--     V163 起解析侧已做 emp→sys_user 翻译; 画布保存即接管, 种子只是开箱兜底)。
--   * 落账回写走 asset 域 AssetApprovalWriteBackNotifier (平移 flow 钩子三步
--     语义, ext 载荷键名共用 AssetConstants.FIELD_*); flow 引擎同刀退役。
-- =====================================================================

ALTER TABLE hros_approval_form DROP CONSTRAINT hros_approval_form_form_type_check;
ALTER TABLE hros_approval_form
    ADD CONSTRAINT hros_approval_form_form_type_check
        CHECK (form_type IN (1, 2, 3, 4, 9, 10, 11, 12, 13, 30, 32,
                             40, 41, 42, 43, 44, 100, 101, 103));

-- 资产五型默认定义 (每型一条, 唯一索引 uk_hros_approval_flow_def_type 兜重;
-- 幂等: 已有定义的型不覆盖 —— 画布保存即单源, 种子只补空白)
INSERT INTO hros_approval_flow_def (form_type, name, tree, scope_kind, scope_values,
                                    dedup_mode, empty_node_mode, enabled)
SELECT t.form_type, t.name, t.tree, 1, '[]'::jsonb, 1, 1, TRUE
FROM (VALUES
    (40, '资产领用默认审批-部门负责人',
     '[{"kind":"approver","mode":"sequence","source":"dept_leader","userIds":[]}]'::jsonb),
    (41, '资产租借默认审批-部门负责人',
     '[{"kind":"approver","mode":"sequence","source":"dept_leader","userIds":[]}]'::jsonb),
    (42, '资产归还默认审批-部门负责人',
     '[{"kind":"approver","mode":"sequence","source":"dept_leader","userIds":[]}]'::jsonb),
    (43, '资产维修默认审批-部门负责人',
     '[{"kind":"approver","mode":"sequence","source":"dept_leader","userIds":[]}]'::jsonb),
    (44, '资产报废默认审批-部门负责人',
     '[{"kind":"approver","mode":"sequence","source":"dept_leader","userIds":[]}]'::jsonb)
) AS t(form_type, name, tree)
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def d
                   WHERE d.form_type = t.form_type AND d.deleted = FALSE);
