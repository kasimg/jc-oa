-- =====================================================================
-- V100__hros_org_schema.sql — hros 复刻一期「组织架构」基座
--   * hros_department        部门树 (编码唯一 / 分管领导 / 排序 / 逻辑删)
--   * hros_job_category      岗位类别树
--   * hros_position          岗位 (名称/编码/类别/所属部门/描述/在职人数统计列)
--   * hros_job_level         职级 (序列 × 档级, 如 P 序列 初级/中级/高级)
--   * hros_department_headcount 编制行 (部门 × 职级 × 名额, 超/缺编由读侧现算)
--   口径: 一期无员工主数据, on_duty_count 为手工维护统计列; 逻辑删表唯一位
--   一律「部分唯一索引 WHERE deleted = FALSE」, 删后可复用编码。
-- =====================================================================

CREATE TABLE hros_department (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    parent_id          BIGINT,                -- 上级部门 (NULL = 根节点)
    name               VARCHAR(100) NOT NULL,
    code               VARCHAR(30)  NOT NULL,
    description        VARCHAR(500),          -- 组织职能描述
    leader_name        VARCHAR(50),           -- 组织负责人 (一期自由文本, 无员工模块)
    branch_leader_name VARCHAR(50),           -- 分管领导
    sort               INT NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_department_code ON hros_department (code) WHERE deleted = FALSE;
CREATE INDEX idx_hros_department_parent ON hros_department (parent_id);
COMMENT ON TABLE hros_department IS '部门/组织树 (复刻一期骨架, 软删)';

CREATE TABLE hros_job_category (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    parent_id   BIGINT,
    name        VARCHAR(100) NOT NULL,
    code        VARCHAR(30)  NOT NULL,
    description VARCHAR(500),
    sort        INT NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_job_category_code ON hros_job_category (code) WHERE deleted = FALSE;
CREATE INDEX idx_hros_job_category_parent ON hros_job_category (parent_id);
COMMENT ON TABLE hros_job_category IS '岗位类别树 (岗位分组维度)';

CREATE TABLE hros_position (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name           VARCHAR(100) NOT NULL,
    code           VARCHAR(30)  NOT NULL,
    category_id    BIGINT       NOT NULL,     -- 岗位类别 (hros_job_category)
    department_id  BIGINT,                    -- 所属部门 (可空 = 未挂组织)
    description    VARCHAR(500),              -- 岗位职责描述
    on_duty_count  INT NOT NULL DEFAULT 0,    -- 在职人数统计列 (一期手工维护, 员工模块接入后改现算)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_position_code ON hros_position (code) WHERE deleted = FALSE;
CREATE INDEX idx_hros_position_category ON hros_position (category_id);
CREATE INDEX idx_hros_position_department ON hros_position (department_id);
COMMENT ON TABLE hros_position IS '岗位主档';

CREATE TABLE hros_job_level (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(50)  NOT NULL,        -- 职级名 (如 初级/中级/高级)
    code        VARCHAR(30)  NOT NULL,
    series      VARCHAR(10)  NOT NULL,        -- 序列标识 (如 P=专业序列, M=管理序列)
    series_name VARCHAR(50)  NOT NULL,        -- 序列显示名
    level_no    INT NOT NULL,                 -- 序列内档级序号 (升序渲染)
    sort        INT NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_job_level_code ON hros_job_level (code) WHERE deleted = FALSE;
COMMENT ON TABLE hros_job_level IS '职级 (序列 × 档级一层建模, 一期不拆通道/分组两张表)';

CREATE TABLE hros_department_headcount (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    department_id BIGINT NOT NULL,
    job_level_id  BIGINT NOT NULL,
    budget        INT    NOT NULL,             -- 编制名额 (>=0)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_hros_headcount_budget CHECK (budget >= 0)
);
CREATE UNIQUE INDEX uk_hros_headcount_dep_level
    ON hros_department_headcount (department_id, job_level_id) WHERE deleted = FALSE;
CREATE INDEX idx_hros_headcount_department ON hros_department_headcount (department_id);
COMMENT ON TABLE hros_department_headcount IS '编制行 (部门 × 职级 × 名额; 超/缺编 = 部门在职合计 对 名额合计, 读侧现算不落列)';
