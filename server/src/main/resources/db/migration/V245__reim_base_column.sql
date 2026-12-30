-- =====================================================================
-- V245__reim_base_column.sql — 报销回写补基地维度 (刀3 补丁, 基地线移交件
-- base-expense.md §六): 整单通过回写 reim_reimbursement.state=2 时同步落
-- base_id = 发起人挂靠基地 (判定 = base 域单源 BaseAffiliationSupport.resolve,
-- 部门沿父链上溯首个挂基地节点命中即停; 未挂折 NULL 不拒)。
-- 统计口径: 报表统计基地维度支出永远读本列 (结构化列), 不解析审批 JSONB 快照;
-- 基地名不落列 (统计读 id join base_info)。
-- =====================================================================

ALTER TABLE reim_reimbursement ADD COLUMN base_id BIGINT;
CREATE INDEX idx_reim_base ON reim_reimbursement (base_id);
COMMENT ON COLUMN reim_reimbursement.base_id IS
    '发起人挂靠基地冗余列 (刀3 补丁: 基地支出统计维度, 报表读列不解析审批快照)';
