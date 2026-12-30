-- =====================================================================
-- V103__hros_personnel_seed.sql — 人事演示种子 (前端联调 / 人工测试用)
--   4 名员工覆盖状态机四档: -1 未填写 / 1 试用 / 2 正式 / 4 已离职 (附离职单),
--   人名一律「张三/李四」类假名, 手机 199 号段假号, 邮箱 .example.test, 无真实数据。
--   部门/岗位编码引用走子查询 (同 V101 手法, 不写死自增 id)。
-- =====================================================================

INSERT INTO hros_employee
    (emp_no, emp_name, sex, mobile, email, department_id, position_id,
     work_status, hire_date, probation_months, formal_dt, remark)
VALUES
    ('SEED-P001', '张三', 1, '19900000001', 'zhangsan.example@example.test',
     (SELECT id FROM hros_department WHERE code = 'SEED-TECH' AND deleted = FALSE),
     (SELECT id FROM hros_position   WHERE code = 'SEED-JOB-01' AND deleted = FALSE),
     1, DATE '2026-09-01', 3, NULL, '演示: 试用期员工 (2026-12-01 前后可转正)'),
    ('SEED-P002', '李四', 0, '19900000002', 'lisi.example@example.test',
     (SELECT id FROM hros_department WHERE code = 'SEED-TECH' AND deleted = FALSE),
     (SELECT id FROM hros_position   WHERE code = 'SEED-JOB-02' AND deleted = FALSE),
     2, DATE '2026-01-05', 3, DATE '2026-04-05', '演示: 已转正员工'),
    ('SEED-P003', '王五', 1, '19900000003', NULL,
     (SELECT id FROM hros_department WHERE code = 'SEED-MKT' AND deleted = FALSE),
     (SELECT id FROM hros_position   WHERE code = 'SEED-JOB-04' AND deleted = FALSE),
     4, DATE '2025-03-01', 0, DATE '2025-03-01', '演示: 已离职员工 (无试用期直转正式后离职)'),
    ('SEED-P004', '赵六', 0, '19900000004', NULL,
     (SELECT id FROM hros_department WHERE code = 'SEED-GM' AND deleted = FALSE),
     (SELECT id FROM hros_position   WHERE code = 'SEED-JOB-05' AND deleted = FALSE),
     -1, NULL, NULL, NULL, '演示: 已建档未确认入职');

-- 王五的已确认离职单 (状态机留痕: 3→4 由确认动作完成)
INSERT INTO hros_employee_leave
    (employee_id, leave_type, leave_reason, leave_reason_desc,
     apply_date, leave_date, confirm_status, remark)
VALUES
    ((SELECT id FROM hros_employee WHERE emp_no = 'SEED-P003' AND deleted = FALSE),
     1, 41, '演示: 家庭原因离职', DATE '2026-08-20', DATE '2026-08-31', 1, '演示数据');

-- 李四的一条已生效异动单 (任职信息已写回主档的留痕示例)
INSERT INTO hros_employee_transfer
    (employee_id, task_type, new_department_id, new_position_id,
     effective_date, change_reason, status, activated_at)
VALUES
    ((SELECT id FROM hros_employee WHERE emp_no = 'SEED-P002' AND deleted = FALSE),
     1,
     (SELECT id FROM hros_department WHERE code = 'SEED-TECH' AND deleted = FALSE),
     (SELECT id FROM hros_position   WHERE code = 'SEED-JOB-02' AND deleted = FALSE),
     DATE '2026-06-01', '演示: 组内调整', 1, now());
