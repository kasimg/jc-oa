-- =====================================================================
-- V135__hros_org_switch_and_data_scope.sql — 组织形态层 4a 段 2「租户开关 + 数据范围」
--
--   * hros_org_switch 租户级组织开关 (7 布尔, §7.9 / §2.10): 原站仅 GET 可读
--     (POST/PUT 均 405, api-paths 无写路径), 故本表只读 —— 服务端不提供写端点,
--     种子值与实测逐项一致 (used_work_type 为唯一 true)。
--   * hros_data_scope_setting 四类数据范围的全选开关 (work_area/dept/
--     contract_company/business_line), 缺省全选 true (探测账号 select_all=true)。
--   * hros_data_scope_object 数据范围勾选明细 (四类对象共用, 按 scope_type 分区):
--     原站 dept 树节点 is_select 由此表派生; 保存采用「整类覆盖」(先物理清后插)。
--     配置表不继承 BaseEntity (无审计/逻辑删语义), 覆盖即物理替换。
--   * 本轮只做配置读写, 不做范围执行 (按范围过滤员工列表属于人事域任务, 见任务书);
--     work_area 树为空时读口回 unknown_group 虚拟根 (虚拟节点不入本表)。
-- =====================================================================

CREATE TABLE hros_org_switch (
    switch_key   VARCHAR(64) PRIMARY KEY,
    switch_value BOOLEAN     NOT NULL DEFAULT FALSE
);
INSERT INTO hros_org_switch (switch_key, switch_value) VALUES
    ('used_job_group',        FALSE),
    ('used_job_level',        FALSE),
    ('used_work_city',        FALSE),
    ('used_work_place',       FALSE),
    ('used_contract_company', FALSE),
    ('used_emp_no',           FALSE),
    ('used_work_type',        TRUE);
COMMENT ON TABLE hros_org_switch IS '租户级组织开关 (7 键只读; 原站写口不可观测, 沙箱不设写端点)';
COMMENT ON COLUMN hros_org_switch.switch_value IS '布尔开关值; 缺行时读口按枚举缺省兜底';

CREATE TABLE hros_data_scope_setting (
    scope_type VARCHAR(32) PRIMARY KEY,
    select_all BOOLEAN     NOT NULL DEFAULT TRUE
);
INSERT INTO hros_data_scope_setting (scope_type, select_all) VALUES
    ('work_area',        TRUE),
    ('dept',             TRUE),
    ('contract_company', TRUE),
    ('business_line',    TRUE);
COMMENT ON TABLE hros_data_scope_setting IS '数据范围全选开关 (四类对象; 缺省全选 true, 探测账号实测口径)';

CREATE TABLE hros_data_scope_object (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    scope_type VARCHAR(32) NOT NULL,
    object_id  BIGINT      NOT NULL,
    CONSTRAINT uk_hros_data_scope_object UNIQUE (scope_type, object_id)
);
CREATE INDEX idx_hros_data_scope_object_type ON hros_data_scope_object (scope_type);
COMMENT ON TABLE hros_data_scope_object IS '数据范围勾选明细 (整类覆盖保存, 物理替换; 不做范围执行)';
COMMENT ON COLUMN hros_data_scope_object.object_id IS '对象 id: dept/work_area 为部门/区域 id; contract_company/business_line 预留';
