-- =====================================================================
-- V137__hros_personnel_flow_layer.sql — 人事流程层 (入转调离 + 回收站 + 档案留痕)
--
--   * hros_employee_transfer 补旧值快照 (old_department_id/old_position_id/
--     old_job_level_id) 与新职级 (new_job_level_id)、单号 (task_number)、撤销三列;
--     status 值域 0 待生效 / 1 已生效 / 2 已撤销 (原站 task_status 1/2/3 的内部码)。
--   * hros_employee_leave 补发起前状态 (before_status, 撤销时回到原态) 与撤销两列;
--     confirm_status 值域 0 待确认 / 1 已确认 / 2 已撤销 (原站 leave_revoke / cancel_leave)。
--   * hros_emp_recycle 员工回收站快照 (原站 GET /api/v1/emp_recycle/ 行快照;
--     租户侧只还原不彻底删, 30 天由应用调度物理清, 见 PersonnelFlowWriteService)。
--   * hros_emp_history 人事动态 (原站 hr_history: 中文句 + ehr:// 深链)。
--   * hros_emp_career 任职记录 (record_type 1 入职段 / 2 异动段, 异动确认收口旧段开新段)。
--   口径: 逻辑删唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V100/V102)。
-- =====================================================================

ALTER TABLE hros_employee_transfer
    ADD COLUMN old_department_id BIGINT,
    ADD COLUMN old_position_id   BIGINT,
    ADD COLUMN old_job_level_id  BIGINT,
    ADD COLUMN new_job_level_id  BIGINT,
    ADD COLUMN task_number       VARCHAR(40),
    ADD COLUMN cancel_reason     VARCHAR(200),
    ADD COLUMN cancelled_at      TIMESTAMPTZ;
ALTER TABLE hros_employee_transfer DROP CONSTRAINT hros_employee_transfer_status_check;
ALTER TABLE hros_employee_transfer
    ADD CONSTRAINT hros_employee_transfer_status_check CHECK (status IN (0, 1, 2));
COMMENT ON COLUMN hros_employee_transfer.status IS '异动单状态: 0 待生效 / 1 已生效 / 2 已撤销';
COMMENT ON COLUMN hros_employee_transfer.task_number IS '异动单号 (服务端生成, 原站 task_number 展示位)';

ALTER TABLE hros_employee_leave
    ADD COLUMN before_status  SMALLINT,
    ADD COLUMN cancelled_at   TIMESTAMPTZ,
    ADD COLUMN cancel_reason  VARCHAR(200);
ALTER TABLE hros_employee_leave DROP CONSTRAINT hros_employee_leave_confirm_status_check;
ALTER TABLE hros_employee_leave
    ADD CONSTRAINT hros_employee_leave_confirm_status_check CHECK (confirm_status IN (0, 1, 2));
COMMENT ON COLUMN hros_employee_leave.confirm_status IS '离职单状态: 0 待确认 / 1 已确认 / 2 已撤销';
COMMENT ON COLUMN hros_employee_leave.before_status IS '发起离职前的在职状态 (撤销时回滚目标)';
CREATE INDEX idx_hros_leave_due ON hros_employee_leave (leave_date)
    WHERE deleted = FALSE AND confirm_status = 0;

CREATE TABLE hros_emp_recycle (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id     BIGINT       NOT NULL,
    emp_name        VARCHAR(50)  NOT NULL,
    mobile          VARCHAR(20),
    email           VARCHAR(100),
    dep_id          BIGINT,
    dep_name        VARCHAR(150),
    job_title_name  VARCHAR(100),
    hire_date       DATE,
    work_status     SMALLINT     NOT NULL,
    work_type       SMALLINT     NOT NULL DEFAULT 0,
    delete_dt       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    open_user_id    BIGINT,
    openid          VARCHAR(100),
    wework_user_id  VARCHAR(100),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_emp_recycle_employee ON hros_emp_recycle (employee_id)
    WHERE deleted = FALSE;
CREATE INDEX idx_hros_emp_recycle_delete_dt ON hros_emp_recycle (delete_dt);
COMMENT ON TABLE hros_emp_recycle IS '员工回收站 (删除快照, 只还原不彻底删; 30 天到期应用侧物理清)';

CREATE TABLE hros_emp_history (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id    BIGINT       NOT NULL,
    add_dt         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    content        VARCHAR(500) NOT NULL,
    emp_detail_url VARCHAR(255),
    remark         VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_emp_history_employee ON hros_emp_history (employee_id, add_dt);
COMMENT ON TABLE hros_emp_history IS '人事动态 (中文句 + emp_detail_url 深链, 按员工倒序)';

CREATE TABLE hros_emp_career (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id      BIGINT      NOT NULL,
    record_type      SMALLINT    NOT NULL CHECK (record_type IN (1, 2)),
    start_dt         DATE,
    end_dt           DATE,
    dep_id           BIGINT,
    position_id      BIGINT,
    job_level_id     BIGINT,
    work_type        SMALLINT,
    work_place_id    BIGINT,
    career_remark    VARCHAR(500),
    career_dt        DATE,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_emp_career_employee ON hros_emp_career (employee_id, start_dt, id);
COMMENT ON TABLE hros_emp_career IS '任职记录 (1 入职段 / 2 异动段; 异动确认收口旧段并开新段)';
