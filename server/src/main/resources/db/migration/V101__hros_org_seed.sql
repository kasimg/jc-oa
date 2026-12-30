-- =====================================================================
-- V101__hros_org_seed.sql — 组织架构演示种子 (前端联调 / 人工测试用)
--   * 部门树: 总经办 → 技术部 / 市场部
--   * 岗位类别: 研发类 / 市场类 / 综合管理类
--   * 职级: P 专业序列 初级 / 中级 / 高级
--   * 岗位 5 个 + 编制行 4 条 (技术部演示超编, 市场部演示满编)
--   名称全部为通用演示词, 不含真实企业/人名。
-- =====================================================================

-- 部门树: 根 = 总经办, 子 = 技术部 / 市场部 (编码引用走子查询, 不写死自增 id)
INSERT INTO hros_department (parent_id, name, code, description, leader_name, branch_leader_name, sort)
VALUES (NULL, '总经办', 'SEED-GM', '公司经营管理中枢', '总经理', '执行董事', 1);

INSERT INTO hros_department (parent_id, name, code, description, leader_name, branch_leader_name, sort)
SELECT (SELECT id FROM hros_department WHERE code = 'SEED-GM' AND deleted = FALSE),
       x.name, x.code, x.descr, x.leader, x.branch, x.sort
FROM (VALUES ('技术部', 'SEED-TECH', '研发、测试与产品职能', '技术负责人', '总经理', 1),
             ('市场部', 'SEED-MKT',  '品牌推广与市场拓展职能', '市场负责人', '总经理', 2))
     AS x(name, code, descr, leader, branch, sort);

-- 岗位类别 (一期平铺三类)
INSERT INTO hros_job_category (parent_id, name, code, description, sort)
VALUES (NULL, '研发类', 'SEED-CAT-RD', '产品、开发、测试等技术岗位分组', 1),
       (NULL, '市场类', 'SEED-CAT-MKT', '品牌、销售、运营岗位分组', 2),
       (NULL, '综合管理类', 'SEED-CAT-ADM', '行政、人事等职能岗位分组', 3);

-- 职级: P 专业序列 三档
INSERT INTO hros_job_level (name, code, series, series_name, level_no, sort)
VALUES ('初级', 'SEED-P1', 'P', '专业序列', 1, 1),
       ('中级', 'SEED-P2', 'P', '专业序列', 2, 2),
       ('高级', 'SEED-P3', 'P', '专业序列', 3, 3);

-- 岗位 5 个 (类别/部门按编码引用)
INSERT INTO hros_position (name, code, category_id, department_id, description, on_duty_count)
VALUES ('Java 开发工程师', 'SEED-JOB-01',
        (SELECT id FROM hros_job_category WHERE code = 'SEED-CAT-RD'),
        (SELECT id FROM hros_department  WHERE code = 'SEED-TECH'), '后端服务开发与维护', 3),
       ('测试工程师', 'SEED-JOB-02',
        (SELECT id FROM hros_job_category WHERE code = 'SEED-CAT-RD'),
        (SELECT id FROM hros_department  WHERE code = 'SEED-TECH'), '功能与回归测试', 2),
       ('产品经理', 'SEED-JOB-03',
        (SELECT id FROM hros_job_category WHERE code = 'SEED-CAT-RD'),
        (SELECT id FROM hros_department  WHERE code = 'SEED-TECH'), '需求分析与产品设计', 1),
       ('市场专员', 'SEED-JOB-04',
        (SELECT id FROM hros_job_category WHERE code = 'SEED-CAT-MKT'),
        (SELECT id FROM hros_department  WHERE code = 'SEED-MKT'), '渠道活动执行与内容运营', 4),
       ('行政主管', 'SEED-JOB-05',
        (SELECT id FROM hros_job_category WHERE code = 'SEED-CAT-ADM'),
        (SELECT id FROM hros_department  WHERE code = 'SEED-GM'), '行政后勤与制度维护', 1);

-- 编制行: 技术部 初级3+中级2=5 名额 vs 在职6 → 超编; 市场部 中级4 vs 在职4 → 满编; 总经办 高级1 vs 在职1 → 满编
INSERT INTO hros_department_headcount (department_id, job_level_id, budget)
VALUES ((SELECT id FROM hros_department WHERE code = 'SEED-TECH'),
        (SELECT id FROM hros_job_level WHERE code = 'SEED-P1'), 3),
       ((SELECT id FROM hros_department WHERE code = 'SEED-TECH'),
        (SELECT id FROM hros_job_level WHERE code = 'SEED-P2'), 2),
       ((SELECT id FROM hros_department WHERE code = 'SEED-MKT'),
        (SELECT id FROM hros_job_level WHERE code = 'SEED-P2'), 4),
       ((SELECT id FROM hros_department WHERE code = 'SEED-GM'),
        (SELECT id FROM hros_job_level WHERE code = 'SEED-P3'), 1);
