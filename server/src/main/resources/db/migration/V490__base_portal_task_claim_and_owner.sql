-- =====================================================================
-- V490__base_portal_task_claim_and_owner.sql — 基地门户 02 号工单
--   * base_task: 去班组化，新增 owner_user_id / owner_name / perf_rule_id
--     （perf_rule_id 允许留空推迟补入；owner_user_id 为空时兼容回落 leader_emp_id）
--   * base_portal_task_claim: 批量领取任务记录表
--     强制 (zone=2, base_id) 硬隔离与局部唯一索引保障批量领取幂等
-- =====================================================================

ALTER TABLE base_task
    ADD COLUMN IF NOT EXISTS owner_user_id BIGINT,
    ADD COLUMN IF NOT EXISTS owner_name VARCHAR(64),
    ADD COLUMN IF NOT EXISTS perf_rule_id BIGINT;

UPDATE base_task
   SET owner_user_id = leader_emp_id,
       owner_name = leader_name
 WHERE owner_user_id IS NULL
   AND leader_emp_id IS NOT NULL;

COMMENT ON COLUMN base_task.owner_user_id IS '任务负责人用户/员工ID（去班组化，兼容旧 leader_emp_id）';
COMMENT ON COLUMN base_task.owner_name IS '任务负责人姓名快照';
COMMENT ON COLUMN base_task.perf_rule_id IS '关联绩效规则ID（允许留空推迟补入）';

CREATE TABLE IF NOT EXISTS base_portal_task_claim (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by      BIGINT,
    created_at      TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by      BIGINT,
    updated_at      TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted         BOOLEAN        NOT NULL DEFAULT FALSE,
    zone            INTEGER        NOT NULL DEFAULT 2,
    base_id         BIGINT         NOT NULL,
    task_id         BIGINT         NOT NULL,
    claimer_user_id BIGINT         NOT NULL,
    claim_date      DATE           NOT NULL,
    claim_status    VARCHAR(24)    NOT NULL DEFAULT 'pending',
    active_flag     BOOLEAN        NOT NULL DEFAULT TRUE
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_bp_task_claim_active
    ON base_portal_task_claim (zone, base_id, task_id, claimer_user_id)
    WHERE deleted = FALSE AND active_flag = TRUE;

CREATE INDEX IF NOT EXISTS idx_bp_task_claim_base_user
    ON base_portal_task_claim (zone, base_id, claimer_user_id)
    WHERE deleted = FALSE;

CREATE INDEX IF NOT EXISTS idx_bp_task_claim_task
    ON base_portal_task_claim (task_id)
    WHERE deleted = FALSE;

COMMENT ON TABLE base_portal_task_claim IS '基地门户任务领取记录表（去班组化，一次领取任务期间持续有效）';
COMMENT ON COLUMN base_portal_task_claim.zone IS '隔离区编码（固定 2 = 基地经营）';
COMMENT ON COLUMN base_portal_task_claim.claim_status IS '领取审批状态: pending / approved / rejected';
