-- =====================================================================
-- V128__hros_job_position.sql — 组织域骨架层 3b 段 2「职务字典」
--
--   * hros_job_position 职务扁平字典 (原站 job_position/*, §7.4):
--     name 必填, 编号/描述/胜任能力可空, emp_count 为统计列, sort 排序。
--   * 与 hros_position (岗位) / hros_job_level (职级) 零外键交叉:
--     原站实测三者接口层互不引用, 职务只作为员工任职维度取值存在 (§7.4)。
--   * emp_count 落列不现算: 任职记录归人事链 (本轮不做), 无员工数据可聚合;
--     列默认 0 与岗位 on_duty_count 同口径, 人事刀接入后改现算。
--   * 不设名称唯一索引: 原站 add 重名语义未观测, 且 merge 口的存在说明允许同义/近义
--     多条并存 (沙箱裁量: 不凭空加约束, 重名过滤由合并动作承担)。
-- =====================================================================

CREATE TABLE hros_job_position (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    serial_no   VARCHAR(50)  NOT NULL DEFAULT '',
    description VARCHAR(500) NOT NULL DEFAULT '',
    competence  VARCHAR(500) NOT NULL DEFAULT '',
    emp_count   INT          NOT NULL DEFAULT 0,
    sort        INT          NOT NULL DEFAULT 0,
    created_by  BIGINT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by  BIGINT,
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted     BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_job_position_sort ON hros_job_position (sort, id);
COMMENT ON TABLE hros_job_position IS '职务扁平字典 (原站 job_position/*; 与岗位/职级零交叉, 名称不设唯一)';
COMMENT ON COLUMN hros_job_position.emp_count IS '挂职务员工数统计列; 人事链未接入, 一期恒 0';
