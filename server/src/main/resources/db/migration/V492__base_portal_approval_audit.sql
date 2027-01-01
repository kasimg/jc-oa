-- =====================================================================
-- V492__base_portal_approval_audit.sql — 基地门户 04 号工单
--   统一审批台（产量审批 / 任务审批）审计与直接生效入账字段
--   1. base_portal_daily_entry: 新增 approved_by / approved_at / posted_at
--      （产量审批通过即写入 posted_at 生效入账，不再存在月底二次量结）
--   2. base_portal_task_claim: 新增 reject_reason / approved_by / approved_at
--   3. 为在途待审记录（pending）建立局部索引以加速统一审批台查询
-- =====================================================================

ALTER TABLE base_portal_daily_entry
    ADD COLUMN IF NOT EXISTS approved_by BIGINT,
    ADD COLUMN IF NOT EXISTS approved_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS posted_at   TIMESTAMP;

CREATE INDEX IF NOT EXISTS idx_bp_daily_entry_pending
    ON base_portal_daily_entry (zone, base_id, entry_date)
    WHERE deleted = FALSE AND approval_status = 'pending';

COMMENT ON COLUMN base_portal_daily_entry.approved_by IS '审批人用户ID（任务负责人或兜底基地负责人）';
COMMENT ON COLUMN base_portal_daily_entry.approved_at IS '审批操作时间';
COMMENT ON COLUMN base_portal_daily_entry.posted_at IS '生效入账时间（产量审批通过即写入，供台账/月报/计薪直接引用）';

ALTER TABLE base_portal_task_claim
    ADD COLUMN IF NOT EXISTS reject_reason VARCHAR(500),
    ADD COLUMN IF NOT EXISTS approved_by   BIGINT,
    ADD COLUMN IF NOT EXISTS approved_at   TIMESTAMP;

CREATE INDEX IF NOT EXISTS idx_bp_task_claim_pending
    ON base_portal_task_claim (zone, base_id, claim_date)
    WHERE deleted = FALSE AND active_flag = TRUE AND claim_status = 'pending';

COMMENT ON COLUMN base_portal_task_claim.reject_reason IS '驳回原因（回显至员工端）';
COMMENT ON COLUMN base_portal_task_claim.approved_by IS '审批人用户ID（任务负责人或兜底基地负责人）';
COMMENT ON COLUMN base_portal_task_claim.approved_at IS '审批操作时间';
