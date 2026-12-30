-- =====================================================================
-- V139__hros_personnel_contract_layer.sql — 人事合同管理族 (台账 + 类型字典 + 签约主体)
--
--   * hros_contract_company  合同签约主体 (原站 v1/contract_company/list 行对象)
--   * hros_contract_type     合同类型字典 (9 档系统类型, work_types = 适用用工性质逗号串)
--   * hros_emp_contract      员工合同台账, 状态 0 执行中 / 1 已解除 / 2 已到期 / 3 未执行 / 4 已终止
--     「已到期」不设定时任务翻转 —— 读时按结束日现算展示态 (同 EcontractMapping 先例),
--     DB 仅在全表扫描/历史导入时落 2; 写侧只写 0/1/3/4。
--   与 hros_con_contract (V122 电子合同台账桩) 刻意分表: 后者是窄口径登记簿, 本表才是
--   人事合同管理族 (类型字典/签约主体/续签/办结/解除终止) 的主账。
--   口径: 逻辑删唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V100/V102/V122)。
-- =====================================================================

CREATE TABLE hros_contract_company (
    id                        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name                      VARCHAR(100) NOT NULL,
    short_name                VARCHAR(50),
    legal_person              VARCHAR(50),
    province_id               BIGINT,
    province_name             VARCHAR(50),
    city_id                   BIGINT,
    city_name                 VARCHAR(50),
    town_id                   BIGINT,
    town_name                 VARCHAR(50),
    address                   VARCHAR(200),
    contact_name              VARCHAR(50),
    group_contract_company_id BIGINT,
    group_id                  BIGINT,
    is_manage                 BOOLEAN NOT NULL DEFAULT FALSE,
    source                    SMALLINT NOT NULL DEFAULT 1,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_contract_company_name ON hros_contract_company (name) WHERE deleted = FALSE;
COMMENT ON TABLE hros_contract_company IS '合同签约主体 (员工合同挂靠的法人公司)';
COMMENT ON COLUMN hros_contract_company.is_manage IS '是否当前管理主体 (同集团多主体时前端默认选中位)';

CREATE TABLE hros_contract_type (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type_number   SMALLINT NOT NULL,
    title         VARCHAR(60) NOT NULL,
    work_types    VARCHAR(30) NOT NULL DEFAULT '',
    is_system     BOOLEAN NOT NULL DEFAULT TRUE,
    is_used       BOOLEAN NOT NULL DEFAULT TRUE,
    order_no      SMALLINT NOT NULL DEFAULT 0,
    remark        VARCHAR(200),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_contract_type_number ON hros_contract_type (type_number) WHERE deleted = FALSE;
COMMENT ON TABLE hros_contract_type IS '合同类型字典 (系统 9 档; is_used=false 不进签订下拉)';
COMMENT ON COLUMN hros_contract_type.work_types IS '适用用工性质码逗号串 (空 = 不限制; 码值同 WorkTypeEnum)';

INSERT INTO hros_contract_type (type_number, title, work_types, order_no, remark) VALUES
    (1,  '固定期限劳动合同',             '0',       1, '约定起止日期的劳动合同'),
    (4,  '无固定期限劳动合同',           '0',       2, '不约定结束日期，需满足法定订立条件'),
    (7,  '以完成一定工作任务为期限',     '0',       3, '以任务完成为终止条件，不约定试用期'),
    (2,  '实习协议',                     '1',       4, '在校生实习期间签订的协议'),
    (3,  '劳务合同',                     '1,2,3,4', 5, '非劳动关系人员的劳务约定'),
    (6,  '返聘协议',                     '3',       6, '退休返聘人员签订的协议'),
    (5,  '劳务派遣合同',                 '1,2,3,4', 7, '派遣人员与用工单位签订的协议'),
    (8,  '借调合同',                     '',        8, '借调三方之间的借调约定'),
    (99, '其他',                         '',        9, '其他合同及协议');

INSERT INTO hros_contract_company (name, short_name, is_manage, source)
VALUES ('示例科技有限公司', '示例科技', TRUE, 1);

CREATE TABLE hros_emp_contract (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id           BIGINT NOT NULL,
    contract_type_id      BIGINT NOT NULL,
    contract_type_number  SMALLINT NOT NULL,
    contract_no           VARCHAR(50) NOT NULL,
    contract_company_id   BIGINT,
    start_date            DATE NOT NULL,
    end_date              DATE CHECK (end_date >= start_date),
    term_year             SMALLINT,
    sign_num              INT NOT NULL DEFAULT 1,
    status                SMALLINT NOT NULL DEFAULT 0 CHECK (status IN (0, 1, 2, 3, 4)),
    sign_date             DATE,
    finalize_date         DATE,
    end_date_actual       DATE,
    end_reason            VARCHAR(200),
    remark                VARCHAR(200),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_emp_contract_no ON hros_emp_contract (contract_no) WHERE deleted = FALSE;
CREATE INDEX idx_hros_emp_contract_employee ON hros_emp_contract (employee_id);
CREATE INDEX idx_hros_emp_contract_status ON hros_emp_contract (status) WHERE deleted = FALSE;
CREATE INDEX idx_hros_emp_contract_end ON hros_emp_contract (end_date) WHERE deleted = FALSE;
COMMENT ON TABLE hros_emp_contract IS '员工合同台账 (签订/续签/办结/解除/终止)';
COMMENT ON COLUMN hros_emp_contract.status IS '合同状态: 0 执行中 / 1 已解除 / 2 已到期 / 3 未执行 / 4 已终止 (2 读时现算, 写侧不落)';
COMMENT ON COLUMN hros_emp_contract.sign_num IS '该员工的第几份合同 (续签递增)';
COMMENT ON COLUMN hros_emp_contract.end_date_actual IS '实际解除/终止日期 (status 1/4 时非空)';
