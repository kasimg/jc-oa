-- =====================================================================
-- V165__approval_flow_runtime.sql — 审批刀A 运行时接线:
--   * hros_approval_form 补 flow_def_id 留痕列: 建链三分 (流程定义 → 路由 → 自选链)
--     命中定义时落 def id; NULL = 未命中定义 (折树过渡期回退 route, 之后自选链)。
--   * 折树不设数据迁移: 定义未建的型运行时自动回退 route 旧链 (行为零变化);
--     管理员在「流程设计」画布保存定义时由前端按现有 route 预填初始树, 确认落库
--     即完成该型的定义接管 (设计偏离「迁移期自动折树」已登记任务计划)。
-- =====================================================================

ALTER TABLE hros_approval_form ADD COLUMN flow_def_id BIGINT;

COMMENT ON COLUMN hros_approval_form.flow_def_id IS '命中流程定义 id (V163 刀A; NULL = 回退 route/自选链)';
