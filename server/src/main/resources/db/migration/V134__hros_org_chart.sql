-- =====================================================================
-- V134__hros_org_chart.sql — 组织形态层 4a 段 1「架构图简版 + 统计」
--
--   * hros_org_company 公司根信息单例 (原站 org_chart/detail 根节点 + stat_info):
--     固定主键 id=1, 不建 identity 自增 —— 全租户只有一行, 与业务主数据表形态不同,
--     故不继承 BaseEntity / 不带 deleted 逻辑删 (单例无删除语义)。
--     无行时读口按「公司」默认名兜底 (原站租户公司名落企业设置, 沙箱本轮不建写口)。
--   * hros_org_agency 管理机构节点 (原站 org_chart/agency/*): 固定 type=4 只在服务端
--     出参时置值, 不落列; deputy 副职数组本轮无写口 (原站 payload 不可观测), 读口恒 []。
--     sort 供同层排序 (原站创建未传时落 0)。
--   * 不建外键: 全库沿用 V100 起的软引用口径; 负责人 emp_id 由写侧校验员工存在。
--   * 管理机构变更留痕本轮不做 (任务书列为可选项; 原站未观测历史接口)。
-- =====================================================================

CREATE TABLE hros_org_company (
    id                BIGINT       PRIMARY KEY,
    name              VARCHAR(100) NOT NULL DEFAULT '公司',
    leader_emp_id     BIGINT,
    leader_name       VARCHAR(100) NOT NULL DEFAULT '',
    leader_job_title  VARCHAR(100) NOT NULL DEFAULT '',
    show_organization BOOLEAN      NOT NULL DEFAULT FALSE,
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);
COMMENT ON TABLE hros_org_company IS '公司根信息单例 (固定 id=1; 无行读口兜底「公司」, 不继承 BaseEntity)';
COMMENT ON COLUMN hros_org_company.leader_job_title IS '公司负责人岗位职务快照 (写入口时由员工岗位回读)';
COMMENT ON COLUMN hros_org_company.show_organization IS '架构图是否展示组织 (原站 show_organization, 本轮只读)';

CREATE TABLE hros_org_agency (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name           VARCHAR(100) NOT NULL,
    leader_emp_id  BIGINT,
    leader_name    VARCHAR(100) NOT NULL DEFAULT '',
    sort           INT          NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_org_agency_sort ON hros_org_agency (sort);
COMMENT ON TABLE hros_org_agency IS '架构图管理机构节点 (原站 org_chart/agency; 出参 type 恒 4, deputy 恒 [])';
COMMENT ON COLUMN hros_org_agency.sort IS '同层排序 (创建缺省 0, 按 sort 升序 + id 升序渲染)';
COMMENT ON COLUMN hros_org_agency.leader_emp_id IS '管理机构负责人员工 id (本轮无写口, 保留结构位)';
