-- =====================================================================
-- V142__hros_personnel_master_detail.sql — 人事主档明细层 (企微人事口径)
--
--   以「企微人事模块参考」(实际在用形态) 为主、2号人事部为底座, 补齐员工详情
--   多行明细与附件元数据。原 V136 的 ov_* 单值列保留 (旧读兼容), 新写侧一律落
--   下列子表; 读侧详情以子表为准, ov_* 只在子表为空时兜底。
--
--   * hros_emp_education        教育经历 (多行: 学历/院校/入学/毕业/专业/学位)
--   * hros_emp_work_exp         工作经历 (多行: 前公司/部门/职位/起止/描述)
--   * hros_emp_emergency        紧急联系人 (多行)
--   * hros_emp_family           家庭成员 (多行)
--   * hros_emp_attachment       统一附件元数据 (员工/合同/入职登记表共用; 文件实体走
--                               FileStore biz=personnel, 本表只存相对路径与展示元数据)
--   * hros_emp_field_display    字段显示开关 (员工档案/入职登记表; 无行 = 默认显示)
--   * hros_emp_reminder         提醒配置 (入职/转正/离职/合同到期/员工统计)
--   * hros_employee 补三列: account 帐号 / entry_source 来源 / seat_no 座位号
--   口径: 逻辑删唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V100/V102)。
-- =====================================================================

ALTER TABLE hros_employee
    ADD COLUMN account      VARCHAR(50),
    ADD COLUMN entry_source SMALLINT NOT NULL DEFAULT 1,
    ADD COLUMN seat_no      VARCHAR(50);
COMMENT ON COLUMN hros_employee.account IS '登录帐号 (企微人事添加员工可填, 可空)';
COMMENT ON COLUMN hros_employee.entry_source IS '入职来源: 1 手动添加 / 2 扫码入职 / 3 审批入职';
COMMENT ON COLUMN hros_employee.seat_no IS '座位号 (在职信息展示位)';

CREATE TABLE hros_emp_education (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id     BIGINT       NOT NULL,
    school          VARCHAR(100) NOT NULL,
    education       SMALLINT,
    enrollment_date DATE,
    graduation_date DATE,
    major           VARCHAR(100),
    degree          SMALLINT,
    sort_no         INT          NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_emp_education_employee ON hros_emp_education (employee_id, sort_no, id)
    WHERE deleted = FALSE;
COMMENT ON TABLE hros_emp_education IS '员工教育经历 (多行; 学历码同 EducationEnum, 学位码同 DegreeEnum)';

CREATE TABLE hros_emp_work_exp (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id     BIGINT       NOT NULL,
    company_name    VARCHAR(150) NOT NULL,
    department_name VARCHAR(100),
    position_name   VARCHAR(100),
    start_date      DATE,
    end_date        DATE,
    work_desc       VARCHAR(500),
    sort_no         INT          NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_emp_work_exp_employee ON hros_emp_work_exp (employee_id, sort_no, id)
    WHERE deleted = FALSE;
COMMENT ON TABLE hros_emp_work_exp IS '员工工作经历 (多行: 前公司/部门/职位/起止/描述)';

CREATE TABLE hros_emp_emergency (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id  BIGINT      NOT NULL,
    contact_name VARCHAR(50) NOT NULL,
    relationship SMALLINT,
    mobile       VARCHAR(30),
    address      VARCHAR(255),
    sort_no      INT         NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_emp_emergency_employee ON hros_emp_emergency (employee_id, sort_no, id)
    WHERE deleted = FALSE;
COMMENT ON TABLE hros_emp_emergency IS '员工紧急联系人 (多行)';
COMMENT ON COLUMN hros_emp_emergency.relationship IS '关系码: 1 父亲 / 2 母亲 / 3 配偶 / 4 子女 / 5 兄弟姐妹 / 6 朋友 / 7 其他';

CREATE TABLE hros_emp_family (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id  BIGINT      NOT NULL,
    member_name  VARCHAR(50) NOT NULL,
    relationship SMALLINT,
    mobile       VARCHAR(30),
    address      VARCHAR(255),
    sort_no      INT         NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_emp_family_employee ON hros_emp_family (employee_id, sort_no, id)
    WHERE deleted = FALSE;
COMMENT ON TABLE hros_emp_family IS '员工家庭成员 (多行)';
COMMENT ON COLUMN hros_emp_family.relationship IS '关系码同 hros_emp_emergency.relationship';

CREATE TABLE hros_emp_attachment (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    owner_type   SMALLINT     NOT NULL CHECK (owner_type IN (1, 2, 3)),
    owner_id     BIGINT       NOT NULL,
    biz_type     SMALLINT     NOT NULL DEFAULT 0 CHECK (biz_type BETWEEN 0 AND 9),
    file_name    VARCHAR(200) NOT NULL,
    stored_path  VARCHAR(300) NOT NULL,
    content_type VARCHAR(100),
    file_size    BIGINT       NOT NULL DEFAULT 0,
    sort_no      INT          NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_emp_attachment_owner ON hros_emp_attachment (owner_type, owner_id, biz_type, sort_no)
    WHERE deleted = FALSE;
COMMENT ON TABLE hros_emp_attachment IS '统一附件元数据 (文件实体在 FileStore biz=personnel, 本表不存二进制)';
COMMENT ON COLUMN hros_emp_attachment.owner_type IS '归属类型: 1 员工 / 2 合同 / 3 入职登记表';
COMMENT ON COLUMN hros_emp_attachment.biz_type IS '材料类型: 0 其他 / 1 员工照片 / 2 身份证人像面 / 3 身份证国徽面 / 4 学位证书 / 5 毕业证书 / 6 前公司离职证明 / 7 奖励证明 / 8 无犯罪证明 / 9 合同附件';

CREATE TABLE hros_emp_field_display (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    field_key          VARCHAR(50) NOT NULL,
    field_group        VARCHAR(30) NOT NULL,
    show_in_archive    BOOLEAN     NOT NULL DEFAULT TRUE,
    show_in_entry_form BOOLEAN     NOT NULL DEFAULT TRUE,
    is_enabled         BOOLEAN     NOT NULL DEFAULT TRUE,
    sort_no            INT         NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_emp_field_display_key ON hros_emp_field_display (field_key)
    WHERE deleted = FALSE;
COMMENT ON TABLE hros_emp_field_display IS '员工字段显示开关 (无行 = 默认显示; 设置页保存时才落行)';

CREATE TABLE hros_emp_reminder (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reminder_type  VARCHAR(30) NOT NULL UNIQUE
        CHECK (reminder_type IN ('entry', 'probation', 'leave', 'contract', 'stats')),
    is_enabled     BOOLEAN     NOT NULL DEFAULT TRUE,
    lead_days      INT         NOT NULL DEFAULT 0 CHECK (lead_days >= 0),
    lead_unit      SMALLINT    NOT NULL DEFAULT 1 CHECK (lead_unit IN (1, 2)),
    monthly_first  BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
COMMENT ON TABLE hros_emp_reminder IS '人事提醒配置 (入职/转正/离职/合同到期/员工统计)';
COMMENT ON COLUMN hros_emp_reminder.lead_unit IS '提前单位: 1 自然日 / 2 工作日';
COMMENT ON COLUMN hros_emp_reminder.monthly_first IS '每月第一个工作日提醒 (true 时忽略 lead_days)';

INSERT INTO hros_emp_reminder (reminder_type, is_enabled, lead_days, lead_unit, monthly_first) VALUES
    ('entry',     TRUE,  5,  2, FALSE),
    ('probation', TRUE,  5,  2, FALSE),
    ('leave',     TRUE,  5,  1, FALSE),
    ('contract',  TRUE, 30,  1, FALSE),
    ('stats',     FALSE, 0,  1, TRUE);
