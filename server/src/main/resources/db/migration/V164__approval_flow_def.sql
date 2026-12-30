-- =====================================================================
-- V164__approval_flow_def.sql — 审批刀A: 流程定义树 (企微同款嵌套画布, 每型一条):
--   * hros_approval_flow_def: form_type 唯一 + tree JSONB 整树 + 类型级发起范围 +
--     链级配置 (去重/空节点兜底, 自 route 收编)。发起时才解析、改定义不影响在途,
--     无版本表。树形状 (v1 AND-only, OR 拆分支):
--       [ {kind: approver|cc, mode, source, userIds|tagIds|level|deptIds+tagIds},
--         {kind: branch, branches: [ {name, priority,
--             conditions: [ {dim, op, values|[value,value2]} ],   -- AND 组
--             nodes: [ ...同形状子序列, 可再嵌 branch ]}, ...],
--           defaultNodes: [ ...默认子序列 ]} ]
--     叶节点 kind/source/mode/载荷与 route 节点同形 (单源 ApprovalNodeParser),
--     来源 7 种 = 现 6 + dept_tag (指定部门中带指定标签)。
--   * 条件维度元数据 (F2 终表, ApprovalConditionDimEnum 单源): 申请部门=全部类型;
--     时长六算子=考勤五型(9/10/11/12/32); 假种=仅请假(9); 金额=薪酬三型(100/101/103);
--     其余型 (资产五型等) v1 仅部门。条件「申请人」项 v1 不做。
--   * 存量 route 不动 (只读并存), 刀B 前的折树数据迁移另行落 (切换同刀位)。
-- =====================================================================

CREATE TABLE hros_approval_flow_def (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    form_type       INT           NOT NULL,   -- 审批类型 (对齐 hros_approval_form.form_type)
    name            VARCHAR(100)  NOT NULL,   -- 定义名 (画布页头展示)
    tree            JSONB         NOT NULL,   -- 流程树 (形状见文件头; 整树保存校验 APR-1093 族)
    scope_kind      SMALLINT      NOT NULL DEFAULT 1 CHECK (scope_kind IN (1, 2, 3, 4)),
                  -- 发起范围 (F1): 1 全员 / 2 部门 / 3 标签 / 4 指定成员
    scope_values    JSONB         NOT NULL DEFAULT '[]'::jsonb,
                  -- 范围值 (按 kind: hros_department id / 标签 id / sys_user id 数组; kind=1 恒空)
    dedup_mode      SMALLINT      NOT NULL DEFAULT 1 CHECK (dedup_mode IN (1, 2, 3)),
                  -- 审批人去重 (对齐 route 同名列; V158)
    empty_node_mode SMALLINT      NOT NULL DEFAULT 1 CHECK (empty_node_mode IN (1, 2)),
                  -- 节点无人兜底 (1 拒绝发起 / 2 跳过空节点; 对齐 route 同名列)
    enabled         BOOLEAN       NOT NULL DEFAULT TRUE,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
-- 每型至多一条定义 (折树后定义单源)
CREATE UNIQUE INDEX uk_hros_approval_flow_def_type
    ON hros_approval_flow_def (form_type) WHERE deleted = FALSE;

COMMENT ON TABLE hros_approval_flow_def IS '审批流程定义树 (企微同款嵌套画布, 每型一条, 软删)';
COMMENT ON COLUMN hros_approval_flow_def.tree IS '流程树 JSONB (叶节点与 route 节点同形, 分支点含 branches+defaultNodes)';
COMMENT ON COLUMN hros_approval_flow_def.scope_kind IS '类型级发起范围 1全员/2部门/3标签/4指定成员';
COMMENT ON COLUMN hros_approval_flow_def.scope_values IS '发起范围值数组 (按 scope_kind 取部门/标签/sys_user id)';
