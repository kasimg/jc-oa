-- =====================================================================
-- V129__hros_employee_label.sql — 组织域骨架层 3b 段 3「员工标签」
--
--   * hros_employee_label 员工标签扁平单层字典 (原站 company_setting/employee_label_list,
--     §7.6): 行形 {label_name,disabled,employee_number,id,company_id} —— 无「标签组」层。
--   * employee_number 为统计列 (挂标签员工数): 员工侧打标归人事域 add-tags-modal, 本轮
--     绑定表未落库, 无行可聚合, 列默认 0 (与岗位 on_duty_count / 职务 emp_count 同口径);
--     人事刀接入后改现算或由绑定表回写, 不在此刀编造绑定表。
--   * 名称部分唯一索引 (deleted=FALSE): 原站重名拦 132222「员工标签名称已存在」(§7.6),
--     逻辑删后同名可再建。
--   * 自动标签不做: 原站行无 label_type/规则字段, 不可观测 (§7.6)。
-- =====================================================================

CREATE TABLE hros_employee_label (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    label_name      VARCHAR(50) NOT NULL,
    disabled        BOOLEAN     NOT NULL DEFAULT FALSE,
    employee_number INT         NOT NULL DEFAULT 0,  -- 挂标签员工数 (人事绑定表未接入, 一期恒 0)
    sort            INT         NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_hros_employee_label_number CHECK (employee_number >= 0)
);
CREATE UNIQUE INDEX uk_hros_employee_label_name ON hros_employee_label (label_name)
    WHERE deleted = FALSE;
CREATE INDEX idx_hros_employee_label_sort ON hros_employee_label (sort, id);
COMMENT ON TABLE hros_employee_label IS '员工标签扁平字典 (原站 company_setting/employee_label*; 无标签组层)';
COMMENT ON COLUMN hros_employee_label.employee_number IS '挂标签员工数统计列; 人事绑定表未接入, 一期恒 0';
