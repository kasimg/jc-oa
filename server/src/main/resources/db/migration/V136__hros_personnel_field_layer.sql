-- =====================================================================
-- V136__hros_personnel_field_layer.sql — 人事字段层 (6a 段 1)
--
--   * hros_employee 宽表列: 对齐原站「归案字段字典」的可落库原语字段
--     (在职信息/个人信息/联系信息/工资社保/其他信息 40-66 组), 派生字段
--     (部门路径/岗位/职级/年龄/司龄/标签) 不落列, 读侧现算。
--   * hros_emp_field        自定义字段定义 (原站 emp_field/info/new 写链):
--       field_key 服务端生成 field_+6 位数字, update/delete 均以 field_key 为键;
--       field_group 只收 10 在职 / 20 基本 / 30 联系 三组 (原站 edit_info 启用组);
--       field_type 1 文本 / 2 数字 / 3 日期 / 4 单选 / 5 多选 / 7 长文本
--       (原站探测证实 1/3/4/5 可建, 2/7 为沙箱补齐的同族控件)。
--   * hros_emp_field_value  员工 × 自定义字段值 (原站写入接受、回读缺口的补齐口;
--       本仓按员工+字段唯一, 值写 TEXT, 展示由定义侧 field_type 决定)。
--   * hros_emp_list_header  花名册列头 (原站 custom_list_field/get_header 的存根;
--       save_header 正确载荷在原站不可观测, 本仓按 action + selected_keys 自拟)。
--   口径: 逻辑删唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V100/V102);
--         新增列全可空, 不影响既有 V102 行; 布尔列默认 FALSE 的四列是行元数据。
-- =====================================================================

ALTER TABLE hros_employee
    ADD COLUMN work_type                 SMALLINT     NOT NULL DEFAULT 0,
    ADD COLUMN capacity                  SMALLINT,
    ADD COLUMN major_report_leader_type  SMALLINT,
    ADD COLUMN major_report_leader_id    BIGINT,
    ADD COLUMN job_position_id           BIGINT,
    ADD COLUMN job_level_id              BIGINT,
    ADD COLUMN full_work_place           VARCHAR(255),
    ADD COLUMN work_city_name            VARCHAR(100),
    ADD COLUMN attendance_no             VARCHAR(50),
    ADD COLUMN work_hour                 VARCHAR(50),
    ADD COLUMN openid                    VARCHAR(100),
    ADD COLUMN recruit                   VARCHAR(100),
    ADD COLUMN contract_company_name     VARCHAR(100),
    ADD COLUMN work_place_id             BIGINT,
    ADD COLUMN emp_fn                    VARCHAR(100),
    ADD COLUMN emp_file_remark           VARCHAR(500),
    ADD COLUMN nickname                   VARCHAR(50),
    ADD COLUMN nameused                   VARCHAR(50),
    ADD COLUMN emp_eng_name               VARCHAR(100),
    ADD COLUMN credentials_type           SMALLINT,
    ADD COLUMN credentials_no             VARCHAR(50),
    ADD COLUMN credentials_effective_date DATE,
    ADD COLUMN birthday                   DATE,
    ADD COLUMN born_date                  DATE,
    ADD COLUMN birthday_in_lunar          BOOLEAN,
    ADD COLUMN is_married                 SMALLINT,
    ADD COLUMN has_children               BOOLEAN,
    ADD COLUMN country                    VARCHAR(50),
    ADD COLUMN nation                     VARCHAR(50),
    ADD COLUMN politics_status            SMALLINT,
    ADD COLUMN native_city_name           VARCHAR(100),
    ADD COLUMN account_city_name          VARCHAR(100),
    ADD COLUMN account_type               SMALLINT,
    ADD COLUMN account_address            VARCHAR(255),
    ADD COLUMN first_work_date            DATE,
    ADD COLUMN blood                      VARCHAR(20),
    ADD COLUMN clothing_size              VARCHAR(20),
    ADD COLUMN height                     VARCHAR(20),
    ADD COLUMN weight                     VARCHAR(20),
    ADD COLUMN health_status              VARCHAR(100),
    ADD COLUMN hobby                      VARCHAR(200),
    ADD COLUMN strengths                  VARCHAR(200),
    ADD COLUMN is_veteran                 BOOLEAN,
    ADD COLUMN health_pic_end_dt          DATE,
    ADD COLUMN constellation              VARCHAR(20),
    ADD COLUMN qq                         VARCHAR(30),
    ADD COLUMN wechat                     VARCHAR(50),
    ADD COLUMN wework_user_id             VARCHAR(100),
    ADD COLUMN work_tel                   VARCHAR(30),
    ADD COLUMN extension                  VARCHAR(20),
    ADD COLUMN work_email                 VARCHAR(100),
    ADD COLUMN residential_address        VARCHAR(255),
    ADD COLUMN wage_card_no               VARCHAR(50),
    ADD COLUMN bank_city_name             VARCHAR(100),
    ADD COLUMN bank_name                  VARCHAR(100),
    ADD COLUMN bank                       VARCHAR(150),
    ADD COLUMN is_first_socialsecurity    BOOLEAN,
    ADD COLUMN is_first_housingfund       BOOLEAN,
    ADD COLUMN social_security_no         VARCHAR(50),
    ADD COLUMN housing_fund_no            VARCHAR(50),
    ADD COLUMN leave_direction            SMALLINT,
    ADD COLUMN head_img_url               VARCHAR(255),
    ADD COLUMN is_bound_archive           BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN is_bound_wechat            BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN is_incorrect               BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN is_secrecy                 BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN ov_education               SMALLINT,
    ADD COLUMN ov_degree                  SMALLINT,
    ADD COLUMN ov_school                  VARCHAR(100),
    ADD COLUMN ov_profession              VARCHAR(100),
    ADD COLUMN ov_enrollment_dt           DATE,
    ADD COLUMN ov_graduation_dt           DATE,
    ADD COLUMN ov_learning_style          VARCHAR(20),
    ADD COLUMN ov_work_name               VARCHAR(100),
    ADD COLUMN ov_work_duty               VARCHAR(500),
    ADD COLUMN ov_marriage_date           DATE,
    ADD COLUMN ov_spouse_name             VARCHAR(50),
    ADD COLUMN ov_spouse_mobile           VARCHAR(30),
    ADD COLUMN ov_spouse_work             VARCHAR(100),
    ADD COLUMN ov_contract_type           VARCHAR(50),
    ADD COLUMN ov_contract_start_dt       DATE,
    ADD COLUMN ov_contract_end_dt         DATE,
    ADD COLUMN ov_contract_year           SMALLINT,
    ADD COLUMN ov_contract_company_name   VARCHAR(100),
    ADD COLUMN ov_contract_sign_num       SMALLINT;

CREATE INDEX idx_hros_employee_job_position ON hros_employee (job_position_id);
CREATE INDEX idx_hros_employee_job_level ON hros_employee (job_level_id);
CREATE INDEX idx_hros_employee_work_place ON hros_employee (work_place_id);
CREATE INDEX idx_hros_employee_work_type ON hros_employee (work_type);
COMMENT ON COLUMN hros_employee.work_type IS '用工性质码 (0 全职/1 实习/2 兼职/3 劳务/4 其他)';
COMMENT ON COLUMN hros_employee.is_married IS '婚姻状况码 (0 未婚/1 已婚/2 离异/3 丧偶)';
COMMENT ON COLUMN hros_employee.ov_education IS '最高学历码 (学历枚举同 EducationEnum)';
COMMENT ON COLUMN hros_employee.is_incorrect IS '异常员工标记 (query_config type=19 口径)';

CREATE TABLE hros_emp_field (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    field_key       VARCHAR(50)  NOT NULL,
    field_name      VARCHAR(100) NOT NULL,
    field_group     SMALLINT     NOT NULL DEFAULT 10 CHECK (field_group IN (10, 20, 30)),
    field_type      SMALLINT     NOT NULL DEFAULT 1 CHECK (field_type IN (1, 2, 3, 4, 5, 7)),
    field_reference VARCHAR(1000),
    is_required     BOOLEAN      NOT NULL DEFAULT FALSE,
    is_used         BOOLEAN      NOT NULL DEFAULT TRUE,
    max_length      SMALLINT     NOT NULL DEFAULT 100,
    field_order     INTEGER      NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_emp_field_key ON hros_emp_field (field_key) WHERE deleted = FALSE;
CREATE INDEX idx_hros_emp_field_group ON hros_emp_field (field_group, field_order, id);
COMMENT ON TABLE hros_emp_field IS '员工自定义字段定义 (field_key 服务端生成, update/delete 以 key 为键)';

CREATE TABLE hros_emp_field_value (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id  BIGINT      NOT NULL,
    field_key    VARCHAR(50) NOT NULL,
    field_value  TEXT,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_emp_field_value ON hros_emp_field_value (employee_id, field_key)
    WHERE deleted = FALSE;
CREATE INDEX idx_hros_emp_field_value_employee ON hros_emp_field_value (employee_id);
COMMENT ON TABLE hros_emp_field_value IS '员工自定义字段值 (员工+字段唯一, 软删)';

CREATE TABLE hros_emp_list_header (
    action        VARCHAR(40) PRIMARY KEY,
    selected_keys TEXT        NOT NULL DEFAULT '',
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
COMMENT ON TABLE hros_emp_list_header IS '花名册列头选择 (action 主键, selected_keys 逗号分隔; 无软删无审计)';

INSERT INTO hros_emp_list_header (action, selected_keys) VALUES
    ('employee', 'head_img_url,emp_name,probation,leave_date,leave_type_text,leave_reason_text,'
        || 'emp_no,dep_name,job_title_name,work_type,hire_date,credentials_type,credentials_no,mobile');
