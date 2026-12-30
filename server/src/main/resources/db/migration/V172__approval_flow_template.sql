-- =====================================================================
-- V172__approval_flow_template.sql — 审批模板体系刀2 (企微式, 2026-10-28 grilling 定方向):
--   * hros_approval_flow_def 一行 = 一个模板: 拆 V164「每型一条」唯一索引, def_kind
--     区分默认流程 (1, 每型恰一条, 部分唯一索引兜底) 与变体 (2, 同型不限量, 保存口
--     范围互斥 + 发起口「变体唯一命中走变体, 无命中走默认」路由)。存量行全部折为默认。
--   * cond_dims = 条件维度开关结果 (dim key 数组; NULL/空 = 全预设)。预设集按控件推导
--     (ApprovalConditionDimEnum.presetDims: 内置组件自带维照旧 + 自定义型金额控件),
--     保存闸两层: condDims ⊆ preset、树内条件 ∈ condDims 折算集。
--   * hros_approval_custom_type 加 ext JSONB = 表单通用控件清单 {"controls":["amount"]}。
--     存量回填缺省同值 = 现状「金额选填恒有」。表单形状挂类型不挂模板: 自动路由发生在
--     提交后, 同型变体表单必须同构 (变体差在流程与范围); 事由/附件恒有不进控件池,
--     v1 控件池仅金额, 其余控件登记刀3 (表单设计器)。
--   * 权限面零变化: 无新端点无新点 (读键 KEY_FLOW_DEF / 写点 approval.flowdef.edit 复用)。
-- =====================================================================

ALTER TABLE hros_approval_flow_def
    ADD COLUMN def_kind SMALLINT NOT NULL DEFAULT 1 CHECK (def_kind IN (1, 2));
-- 存量行即各型唯一定义, DEFAULT 1 直接折为默认流程
DROP INDEX uk_hros_approval_flow_def_type;
CREATE UNIQUE INDEX uk_hros_approval_flow_def_default
    ON hros_approval_flow_def (form_type) WHERE def_kind = 1 AND deleted = FALSE;
ALTER TABLE hros_approval_flow_def ADD COLUMN cond_dims JSONB;
COMMENT ON COLUMN hros_approval_flow_def.def_kind IS
    '模板种类 1 默认流程 (每型恰一) / 2 变体 (同型不限量, 范围互斥 + 发起路由)';
COMMENT ON COLUMN hros_approval_flow_def.cond_dims IS
    '条件维度开关 (dim key 数组; NULL/空 = 全预设, 预设集 presetDims 按控件推导)';

ALTER TABLE hros_approval_custom_type
    ADD COLUMN ext JSONB NOT NULL DEFAULT '{"controls":["amount"]}';
COMMENT ON COLUMN hros_approval_custom_type.ext IS
    '表单通用控件清单 {"controls":["amount"]}; 事由/附件恒有不进池, 表单形状挂类型不挂模板';
