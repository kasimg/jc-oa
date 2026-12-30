-- =====================================================================
-- V143__hros_personnel_ledger_layer.sql — 人事 P2 刀1: 台账层
--   * hros_emp_formal_task 转正单 (P2 单据化底座): 确认制单据, 0 待确认 / 1 已确认;
--     待确认在途唯一位 (部分唯一索引, 对齐异动/离职 uk 口径); 确认时快照
--     部门/岗位/职级/试用期 (台账「转正时部门/职位/职级」列数据源)。
--   * hros_approval_form.form_type 扩人事套件四类, 码位对齐原站 type_list
--     (recon/specs/approval.md §2.8〔人101〕: 1 录用 / 2 转正 / 3 离职 / 4 调岗)。
--     有意偏离登记: 原站审批通过自动生效 (转正→work_status=2 等), 沙箱口径为
--     「纯展示不闸」—— 人事侧只经 RefMapper 只读展示审批状态, 审批通过不回写人事状态。
--   * hros_employee_transfer / hros_employee_leave 加 approval_form_id 引用列 (可空)。
--   口径: 逻辑删唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V102/V137)。
-- =====================================================================

CREATE TABLE hros_emp_formal_task (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id      BIGINT      NOT NULL,
    formal_date      DATE        NOT NULL,          -- 拟定转正日期 (确认后落 hros_employee.formal_dt)
    probation_months SMALLINT,                      -- 确认时试用期快照 (月)
    note             VARCHAR(500),                  -- 转正备注
    department_id    BIGINT,                        -- 确认时部门快照
    position_id      BIGINT,                        -- 确认时岗位快照
    job_level_id     BIGINT,                        -- 确认时职级快照
    approval_form_id BIGINT,                        -- 关联审批单 id (hros_approval_form, 可空)
    status           SMALLINT    NOT NULL DEFAULT 0 CHECK (status IN (0, 1)),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_formal_pending ON hros_emp_formal_task (employee_id)
    WHERE deleted = FALSE AND status = 0;
CREATE INDEX idx_hros_formal_employee ON hros_emp_formal_task (employee_id);
COMMENT ON TABLE hros_emp_formal_task IS '转正单 (0 待确认 / 1 已确认; 确认落员工 formal_dt 与时点快照)';
COMMENT ON COLUMN hros_emp_formal_task.approval_form_id IS '关联审批单 id (可空; 纯展示不闸, 审批通过不回写人事状态)';

ALTER TABLE hros_approval_form DROP CONSTRAINT hros_approval_form_form_type_check;
ALTER TABLE hros_approval_form
    ADD CONSTRAINT hros_approval_form_form_type_check CHECK (form_type IN (1, 2, 3, 4, 9, 10, 12));
COMMENT ON COLUMN hros_approval_form.form_type IS
    '单据类型: 1 录用 / 2 转正 / 3 离职 / 4 调岗 (人事套件, 码位对齐原站 type_list) / 9 请假 / 10 公出 / 12 加班';

ALTER TABLE hros_employee_transfer ADD COLUMN approval_form_id BIGINT;
COMMENT ON COLUMN hros_employee_transfer.approval_form_id IS '关联审批单 id (可空; 纯展示不闸)';

ALTER TABLE hros_employee_leave ADD COLUMN approval_form_id BIGINT;
COMMENT ON COLUMN hros_employee_leave.approval_form_id IS '关联审批单 id (可空; 纯展示不闸)';
