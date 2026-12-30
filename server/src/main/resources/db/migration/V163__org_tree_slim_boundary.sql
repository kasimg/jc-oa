-- =====================================================================
-- V163__org_tree_slim_boundary.sql — 组织树定形 (分公司数据域前置刀, 任务计划
--   docs/任务计划-分公司数据域-2026-10-27.md 阶段一; 树形契约 permission-governance §12.3)
--
--   目标树形 (用户组织图 2026-10-27, 岗位是档案头衔不进树):
--     总经办 (公司, type_key=1)
--     ├─ 财务部 / 技术部 / 项目部 / 人事部 / 商务部 / 采购部   (部门, 2)
--     └─ 基地运营部 (部门, 2)
--        ├─ 镇江保密区 (分支机构, 5)      ├─ 常州子公司 (子公司, 6)
--        ├─ 毕节子公司 (6)                ├─ 金华子公司 (6)
--        ├─ 马鞍山子公司 (6)              └─ 肇庆基地 (分支机构, 5)
--
--   * 市场部【改名】商务部 (serial_no=SEED-MKT 保留: PersonnelFlowTestSupport /
--     OrgExcelEmployeeChainTest 按 serial_no 引用种子, 改名零破坏); 岗位 JOB-04 随改商务专员。
--   * 边界类型节点 (5/6/7) = 分公司数据域边界; 写口防嵌套守卫 ORG-1105 同刀上线
--     (OrgDepartmentWriteService.assertBoundaryNotNested)。
--   * 运营总监演示: 档案挂项目部 (一人一档一部门), 基地运营部 leader_emp_id 指他
--     (分管走负责人字段); 数据域冒烟 = 账号手动清单勾「基地运营部」(B 刀阶段二)。
--   * 编码引用全走子查询 (同 V101/V103/V161 手法); 名称全演示词, 无真实数据。
-- =====================================================================

-- 1) 总经办 → 公司类型; sort 对齐组织图 (财务0/技术1/项目2/人事3/商务4/采购5/基地运营6)
UPDATE hros_department SET category = 1 WHERE serial_no = 'SEED-GM' AND deleted = FALSE;
UPDATE hros_department SET sort = 4 WHERE serial_no = 'SEED-MKT' AND deleted = FALSE;

-- 2) 市场部 → 商务部 (serial_no 保留); 其下市场专员岗随改商务专员
UPDATE hros_department SET name = '商务部', description = '商务报价、合同与客户对接职能'
 WHERE serial_no = 'SEED-MKT' AND deleted = FALSE;
UPDATE hros_position SET name = '商务专员'
 WHERE job_title_number = 'SEED-JOB-04' AND deleted = FALSE;

-- 3) 新职能部 ×4 + 基地运营部 (parent = 总经办)
INSERT INTO hros_department (parent_id, name, serial_no, description, category, sort)
SELECT (SELECT id FROM hros_department WHERE serial_no = 'SEED-GM' AND deleted = FALSE),
       x.name, x.serial_no, x.descr, 2, x.sort
FROM (VALUES ('财务部',     'SEED-FIN',     '财务核算与资金职能', 0),
             ('项目部',     'SEED-PRJ',     '项目交付与运营职能', 2),
             ('人事部',     'SEED-HR',      '人事招聘与组织发展职能', 3),
             ('采购部',     'SEED-PUR',     '采购与供应商管理职能', 5),
             ('基地运营部', 'SEED-BASEOPS', '六大基地/子公司运营管理条线', 6))
     AS x(name, serial_no, descr, sort)
WHERE NOT EXISTS (SELECT 1 FROM hros_department WHERE serial_no = x.serial_no AND deleted = FALSE);

-- 4) 六边界节点 (parent = 基地运营部; 类型 5/6 = 数据域边界)
INSERT INTO hros_department (parent_id, name, serial_no, description, category, sort)
SELECT (SELECT id FROM hros_department WHERE serial_no = 'SEED-BASEOPS' AND deleted = FALSE),
       x.name, x.serial_no, x.descr, x.category, x.sort
FROM (VALUES ('镇江保密区',   'SEED-ZJK', '保密交付基地 (分支机构)', 5, 1),
             ('常州子公司',   'SEED-CZ',  '常州子公司', 6, 2),
             ('毕节子公司',   'SEED-BJ',  '毕节子公司', 6, 3),
             ('金华子公司',   'SEED-JH',  '金华子公司', 6, 4),
             ('马鞍山子公司', 'SEED-MA',  '马鞍山子公司', 6, 5),
             ('肇庆基地',     'SEED-ZQ',  '肇庆交付基地 (分支机构)', 5, 6))
     AS x(name, serial_no, descr, category, sort)
WHERE NOT EXISTS (SELECT 1 FROM hros_department WHERE serial_no = x.serial_no AND deleted = FALSE);

-- 5) 运营总监演示岗 (挂项目部; 综合管理类)
INSERT INTO hros_position (name, job_title_number, job_title_group_id, department_id,
                           duty, on_duty_count, is_management)
SELECT '运营总监', 'SEED-JOB-06',
       (SELECT id FROM hros_job_category WHERE code = 'SEED-CAT-ADM' AND deleted = FALSE),
       (SELECT id FROM hros_department  WHERE serial_no = 'SEED-PRJ' AND deleted = FALSE),
       '基地运营条线分管', 1, TRUE
  WHERE NOT EXISTS (SELECT 1 FROM hros_position
                     WHERE job_title_number = 'SEED-JOB-06' AND deleted = FALSE);

-- 6) 运营总监演示员工 (照 V161 假名手法; 无登录账号, B 刾阶段二再桥)
INSERT INTO hros_employee
    (emp_no, emp_name, sex, mobile, email, department_id, position_id,
     work_status, hire_date, probation_months, formal_dt, remark)
SELECT 'SEED-P006', '钱运营', 1, '19900000006', 'qianyunying.example@example.test',
       (SELECT id FROM hros_department WHERE serial_no = 'SEED-PRJ' AND deleted = FALSE),
       (SELECT id FROM hros_position   WHERE job_title_number = 'SEED-JOB-06' AND deleted = FALSE),
       2, DATE '2025-03-01', 3, DATE '2025-06-01',
       '演示: 运营总监 (档案挂项目部, 基地运营部 leader; 数据域冒烟=手动清单勾基地运营部)'
  WHERE NOT EXISTS (SELECT 1 FROM hros_employee WHERE emp_no = 'SEED-P006' AND deleted = FALSE);

-- 7) 基地运营部 leader = 运营总监 (leader_name 姓名快照写时落定, 同 V161 手法)
UPDATE hros_department
   SET leader_emp_id = (SELECT id FROM hros_employee WHERE emp_no = 'SEED-P006' AND deleted = FALSE),
       leader_name   = '钱运营'
 WHERE serial_no = 'SEED-BASEOPS' AND deleted = FALSE
   AND leader_emp_id IS DISTINCT FROM
       (SELECT id FROM hros_employee WHERE emp_no = 'SEED-P006' AND deleted = FALSE);
