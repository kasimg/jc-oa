-- =====================================================================
-- V119__hros_payroll_seed.sql — 薪酬配置面演示种子 (前端联调 / 人工测试用)
--   1) 系统工资项目 x4: 基本工资/绩效工资 (应发)、考勤扣款 (扣项)、个人所得税 (扣项计税),
--      is_system=TRUE 只由本播种产生 (写侧恒 false, SAL-1005 禁删); 人名/数据全假口径。
--   2) 演示模板 x1「标准月度工资表」挂全部四条项目 (列序 = 播种序)。
--   3) 演示薪资组 x1「演示薪资组」: 发薪日 15、自然月周期 (1..31)、挂上述模板、
--      圈定 SEED-TECH 部门快照; 组员物化 = SEED-TECH 在册员工 (work_status≠4,
--      即张三/李四 —— 与考勤组重叠不冲突, 两域 member 表各自一人一组, 〔自研定案〕)。
--   引用 id 全走子查询 (同 V103/V109/V111 手法, 不写死自增 id); JSONB 快照出字符串数组
--   (与写侧 OaJsonb idSnapshot 口径一致)。
-- =====================================================================

INSERT INTO hros_sal_item (name, category, is_system, include_gross, taxable, include_net, include_cost, sort_order) VALUES
    ('基本工资',   1, TRUE, TRUE,  TRUE,  TRUE,  TRUE,  10),
    ('绩效工资',   1, TRUE, TRUE,  TRUE,  TRUE,  TRUE,  20),
    ('考勤扣款',   2, TRUE, TRUE,  TRUE,  TRUE,  FALSE, 30),
    ('个人所得税', 2, TRUE, FALSE, TRUE,  TRUE,  FALSE, 40);

INSERT INTO hros_sal_template (name, item_ids)
VALUES ('标准月度工资表',
        jsonb_build_array(
            (SELECT CAST(id AS TEXT) FROM hros_sal_item WHERE name = '基本工资'   AND deleted = FALSE),
            (SELECT CAST(id AS TEXT) FROM hros_sal_item WHERE name = '绩效工资'   AND deleted = FALSE),
            (SELECT CAST(id AS TEXT) FROM hros_sal_item WHERE name = '考勤扣款'   AND deleted = FALSE),
            (SELECT CAST(id AS TEXT) FROM hros_sal_item WHERE name = '个人所得税' AND deleted = FALSE)));

INSERT INTO hros_sal_group (name, pay_day, period_start_day, period_end_day, template_id, scope_department_ids, enabled)
VALUES ('演示薪资组', 15, 1, 31,
        (SELECT id FROM hros_sal_template WHERE name = '标准月度工资表' AND deleted = FALSE),
        jsonb_build_array((SELECT CAST(id AS TEXT) FROM hros_department
                            WHERE code = 'SEED-TECH' AND deleted = FALSE)),
        TRUE);

INSERT INTO hros_sal_group_member (group_id, employee_id)
SELECT g.id, e.id
  FROM hros_sal_group g, hros_employee e
 WHERE g.name = '演示薪资组' AND g.deleted = FALSE
   AND e.deleted = FALSE AND e.work_status <> 4
   AND e.department_id = (SELECT id FROM hros_department WHERE code = 'SEED-TECH' AND deleted = FALSE);
