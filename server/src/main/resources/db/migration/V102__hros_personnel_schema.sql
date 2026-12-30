-- =====================================================================
-- V102__hros_personnel_schema.sql — hros 复刻二期「人事主档 + 入转离单据」
--   * hros_employee           花名册主档 (工号/姓名/性别/手机邮箱/部门/岗位/
--                             work_status 状态机 -1未填写→1试用→2正式→3待离职→4已离职,
--                             口径 = 写侧探测 recon/probe/personnel-probe.jsonl)
--   * hros_employee_leave     离职单 (类型/原因枚举码 + 申请日/最后工作日 + 确认状态;
--                             3→4 由「确认时离职日已到」驱动 —— 原站是日期驱动静默过渡,
--                             本仓在 confirm 显式报错, 见 PersonnelErrorCode PER-1026 注释)
--   * hros_employee_transfer  异动单轻表 (调岗/晋升/降级, 待生效唯一位 = 在途禁二次,
--                             对齐原站 transfer_running 语义)
--   口径: 逻辑删表唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V100);
--         性别/状态/类型/原因全部存枚举码整数, CHECK 兜底 (探测证实原站非枚举码直接 800015 拒)。
-- =====================================================================

CREATE TABLE hros_employee (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    emp_no           VARCHAR(30),               -- 工号 (可空; 非空时未删行内唯一)
    emp_name         VARCHAR(50)  NOT NULL,     -- 姓名 (字符集闸在写侧: 中文/字母/·, 拒下划线等)
    sex              SMALLINT     NOT NULL,     -- 0=女 1=男 (探测: 其余值原站直接拒)
    mobile           VARCHAR(20),
    email            VARCHAR(100),
    department_id    BIGINT,                    -- hros_department (可空 = 未挂部门, 原站入职可无部门)
    position_id      BIGINT,                    -- hros_position
    work_status      SMALLINT     NOT NULL DEFAULT -1
        CHECK (work_status IN (-1, 1, 2, 3, 4)),
    hire_date        DATE,                      -- 入职日期
    probation_months SMALLINT
        CHECK (probation_months BETWEEN 0 AND 6), -- 试用期月数, 0 = 无试用期 (确认入职直转正式)
    formal_dt        DATE,                      -- 转正日期
    remark           VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_employee_emp_no ON hros_employee (emp_no) WHERE deleted = FALSE;
CREATE INDEX idx_hros_employee_department ON hros_employee (department_id);
CREATE INDEX idx_hros_employee_status ON hros_employee (work_status);
COMMENT ON TABLE hros_employee IS '员工花名册主档 (work_status 状态机 -1/1/2/3/4, 软删)';

CREATE TABLE hros_employee_leave (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id       BIGINT NOT NULL,
    leave_type        SMALLINT NOT NULL CHECK (leave_type BETWEEN 1 AND 6), -- 1主动/2到期/3辞退/4裁员/5开除/6自动
    leave_reason      SMALLINT NOT NULL,        -- 枚举码 {1,2,3,41,42,43,44} (探测 leave_reason/list 全量)
    leave_reason_desc VARCHAR(200),
    apply_date        DATE NOT NULL,            -- 离职申请日期
    leave_date        DATE NOT NULL,            -- 最后工作日 (未来日期 = 待离职挂起, 到期后才可确认)
    confirm_status    SMALLINT NOT NULL DEFAULT 0 CHECK (confirm_status IN (0, 1)),
    confirmed_at      TIMESTAMPTZ,
    remark            VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
-- 一人同时只允许一张待确认离职单 (确认后可再发起, 代码闸 PER-1022 + 此处兜底)
CREATE UNIQUE INDEX uk_hros_leave_pending ON hros_employee_leave (employee_id)
    WHERE deleted = FALSE AND confirm_status = 0;
CREATE INDEX idx_hros_leave_employee ON hros_employee_leave (employee_id);
COMMENT ON TABLE hros_employee_leave IS '离职单 (申请→确认; 确认生效时员工 3→4, 软删)';

CREATE TABLE hros_employee_transfer (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id       BIGINT NOT NULL,
    task_type         SMALLINT NOT NULL CHECK (task_type IN (1, 2, 3)), -- 1调岗/2晋升/3降级 (样023 全集的子集)
    new_department_id BIGINT,
    new_position_id   BIGINT,
    effective_date    DATE NOT NULL,            -- 期望生效日 (一期 confirm 即落, 不做日期调度, 见写服务注释)
    change_reason     VARCHAR(200),             -- 异动原因自由文本 (原站 unusual_change_reason 字典后置)
    status            SMALLINT NOT NULL DEFAULT 0 CHECK (status IN (0, 1)), -- 0待生效/1已生效
    activated_at      TIMESTAMPTZ,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
-- 在途异动唯一位: 同员工至多一张待生效单 (原站 transfer_running=true 期间禁二次异动/离职)
CREATE UNIQUE INDEX uk_hros_transfer_pending ON hros_employee_transfer (employee_id)
    WHERE deleted = FALSE AND status = 0;
CREATE INDEX idx_hros_transfer_employee ON hros_employee_transfer (employee_id);
COMMENT ON TABLE hros_employee_transfer IS '异动单轻表 (任职部门/岗位变更, 确认生效后写回主档, 软删)';
