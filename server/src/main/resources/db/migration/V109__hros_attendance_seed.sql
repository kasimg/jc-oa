-- =====================================================================
-- V109__hros_attendance_seed.sql — 考勤演示种子 (前端联调 / 人工测试用)
--   1) 账号桥接: 张三(SEED-P001) ↔ seed_apr01、李四(SEED-P002) ↔ seed_apr02
--      (两账号 V106 起可登录, 口令 Approve2026; 日结「已批假单冲抵」联动可跑)。
--   2) 演示考勤组: 固定班 09:00-18:00 + 午休 12:00-13:00 + 周一至周五,
--      圈定部门 = 技术部 (SEED-TECH), 成员按 V108 展开口径物化到 member 表
--      (未删且非离职 work_status<>4 —— 张三/李四入组, 王五已离职不入)。
--   3) 打卡流水演示: 张三 2026-10-20 上下班两张正常卡 (日结重算后可见「正常」)。
--   4) 已批请假单演示: 李四 2026-10-20 一天年假 (seed_apr02 发起, seed_apr01 已同意)
--      —— 重算 2026-10-20 该员工日结应落「请假」冲抵。
--   人名一律假名, 手机 199 虚号, 无真实数据; 引用 id 全走子查询 (同 V103/V105 手法)。
-- =====================================================================

-- 1) 账号桥接列播种 (花名册员工 ↔ 登录账号)
UPDATE hros_employee SET sys_user_id = (SELECT id FROM sys_user WHERE username = 'seed_apr01')
 WHERE emp_no = 'SEED-P001' AND deleted = FALSE;
UPDATE hros_employee SET sys_user_id = (SELECT id FROM sys_user WHERE username = 'seed_apr02')
 WHERE emp_no = 'SEED-P002' AND deleted = FALSE;

-- 2) 演示考勤组 + 成员物化
INSERT INTO hros_att_group
    (name, work_start, work_end, rest_start, rest_end, workdays, enabled,
     scope_department_ids, scope_employee_ids)
VALUES
    ('演示考勤组', TIME '09:00', TIME '18:00', TIME '12:00', TIME '13:00', 31, TRUE,
     jsonb_build_array((SELECT CAST(id AS TEXT) FROM hros_department
                         WHERE code = 'SEED-TECH' AND deleted = FALSE)),
     '[]'::jsonb);

INSERT INTO hros_att_group_member (group_id, employee_id)
SELECT g.id, e.id
  FROM hros_att_group g, hros_employee e
 WHERE g.name = '演示考勤组' AND g.deleted = FALSE
   AND e.deleted = FALSE AND e.work_status <> 4
   AND e.department_id = (SELECT id FROM hros_department WHERE code = 'SEED-TECH' AND deleted = FALSE);

-- 3) 张三 2026-10-20 正常上下班卡 (东八区墙钟, timestamptz 显式带时区落 UTC)
INSERT INTO hros_att_punch (employee_id, group_id, work_date, punch_type, punched_at, source)
VALUES
    ((SELECT id FROM hros_employee WHERE emp_no = 'SEED-P001' AND deleted = FALSE),
     (SELECT id FROM hros_att_group WHERE name = '演示考勤组' AND deleted = FALSE),
     DATE '2026-10-20', 1, TIMESTAMPTZ '2026-10-20 09:00:00+08', 1),
    ((SELECT id FROM hros_employee WHERE emp_no = 'SEED-P001' AND deleted = FALSE),
     (SELECT id FROM hros_att_group WHERE name = '演示考勤组' AND deleted = FALSE),
     DATE '2026-10-20', 2, TIMESTAMPTZ '2026-10-20 18:00:00+08', 1);

-- 4) 李四已批请假单 (类型 9 请假, 状态 2 已通过; 链上一级 seed_apr01 同意留痕)
INSERT INTO hros_approval_form
    (form_type, status, applicant_user_id, reason, start_date, end_date)
VALUES
    (9, 2, (SELECT id FROM sys_user WHERE username = 'seed_apr02'),
     '演示: 年假一天 (考勤日结冲抵样例)', DATE '2026-10-20', DATE '2026-10-20');

INSERT INTO hros_approval_step (form_id, seq, approver_user_id, action, comment, acted_at)
VALUES
    ((SELECT id FROM hros_approval_form
       WHERE reason = '演示: 年假一天 (考勤日结冲抵样例)'),
     1, (SELECT id FROM sys_user WHERE username = 'seed_apr01'), 2, '演示: 同意', now());
