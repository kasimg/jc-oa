-- =====================================================================
-- V133__hros_position_relation_and_dept_job_manning.sql — 组织域 3c-2
--
--   * hros_position_relation 岗位汇报关系有向边 (子岗 → 父岗, 一行一条边)。
--     原站 relation/update 收 parent_job_title[] / children_job_title[] 两组 id 数组,
--     从任一侧设置都会在另一侧回填 (seq=152~155 实测): 双向一致用「边表」天然表达,
--     不落两份真值。parent_job_title_text / children_job_title_text 仍是快照列
--     (V131 已建), 结构化关系变更时按边表现拼回写。
--   * hros_department_job_title_manning 部门 × 岗位编制行 (原站
--     department_job_title_manning, §7.3 seq=241~244): 一行 = 一个部门给一个岗位设的编制数;
--     部分唯一索引 (department_id, job_title_id) WHERE deleted = FALSE, 删后可重建。
--     原站 list 有行仍回 []、update 才生效 (口径不同步缺陷) 不复刻, 本仓 list 返回真实行。
--   * 不建外键: 全库沿用 V100 起的软引用口径 (部门/岗位/员工均为逻辑删, 引用由写侧校验)。
-- =====================================================================

CREATE TABLE hros_position_relation (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_title_id         BIGINT NOT NULL,   -- 子岗 (汇报方)
    parent_job_title_id  BIGINT NOT NULL,   -- 父岗 (被汇报方)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_hros_position_relation_not_self CHECK (job_title_id <> parent_job_title_id)
);
CREATE UNIQUE INDEX uk_hros_position_relation_edge
    ON hros_position_relation (job_title_id, parent_job_title_id) WHERE deleted = FALSE;
CREATE INDEX idx_hros_position_relation_child ON hros_position_relation (job_title_id);
CREATE INDEX idx_hros_position_relation_parent ON hros_position_relation (parent_job_title_id);
COMMENT ON TABLE hros_position_relation IS '岗位汇报关系边 (子岗 job_title_id 汇报给父岗 parent_job_title_id; 双向读取同一行)';

CREATE TABLE hros_department_job_title_manning (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    department_id BIGINT NOT NULL,
    job_title_id  BIGINT NOT NULL,
    manning       INT    NOT NULL,           -- 部门给该岗位的编制数 (0~999999)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_hros_dept_job_manning_value CHECK (manning BETWEEN 0 AND 999999)
);
CREATE UNIQUE INDEX uk_hros_dept_job_manning_pair
    ON hros_department_job_title_manning (department_id, job_title_id) WHERE deleted = FALSE;
CREATE INDEX idx_hros_dept_job_manning_department
    ON hros_department_job_title_manning (department_id);
COMMENT ON TABLE hros_department_job_title_manning IS '部门 × 岗位编制行 (原站 department_job_title_manning; 部分唯一索引, 软删)';
COMMENT ON COLUMN hros_department_job_title_manning.manning IS '编制数 0~999999; full_count 由员工表在职人数现算, 不落列';
