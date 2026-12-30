-- =====================================================================
-- db/seed/base.sql — 基地域演示数据 (基地/任务/成员/日报/月结样例; 非 migration)
--   性质: 业务 seed 禁进 flyway 目录, 落 db/seed/ 由 reset-dev.sh 按序重放;
--         生产 Flyway-only 不灌本文件 (生产无演示基地, 与 project.sql 同规)。
--   依赖: project.sql 先跑 (演示任务绑定演示项目 id 1/5); V163 演示树 (SEED-ZJK/CZ/
--         BJ/JH/MA/ZQ 六边界节点) 已由 Flyway 建好; V103 演示员工 (张三/李四) 已在。
--   形状: V233 后一任务一组合 (data_type/unit/stage/floor_qty 上提任务行,
--         base_task_unit/base_task_plan_log 已退役; 日报 items JSONB → qty 列)。
--   幂等: 先清本域表再插 (settle_log → settle_row → settle → daily_log → daily →
--         member → task → base_info), 可反复执行。
--   装载: bash server/reset-dev.sh (SEEDS 数组登记) 或 psql -f db/seed/base.sql。
-- =====================================================================

SET TIME ZONE 'Asia/Shanghai';

BEGIN;

-- ---------- 清空本域 (先子表后主表; 顺手清本文件自建的演示员工) ----------
DELETE FROM base_task_settle_log;
DELETE FROM base_task_settle_row;
DELETE FROM base_task_settle;
DELETE FROM base_task_daily_log;
DELETE FROM base_task_daily;
DELETE FROM base_task_member;
DELETE FROM base_task;
DELETE FROM base_info;
DELETE FROM hros_employee WHERE emp_no IN ('SEED-P101', 'SEED-P102');

-- ---------- 基地演示员工 ×2 (挂基地子树, 开支报表「基本工资块」可演; 假名假号) ----------
INSERT INTO hros_employee
    (emp_no, emp_name, sex, mobile, email, department_id, position_id,
     work_status, hire_date, probation_months, formal_dt, remark)
VALUES
    ('SEED-P101', '王基地', 1, '19900000101', 'wangjidi.example@example.test',
     (SELECT id FROM hros_department WHERE serial_no = 'SEED-CZ' AND deleted = FALSE),
     NULL, 2, DATE '2026-01-05', 0, DATE '2026-01-05', '演示: 基地员工 (常州子公司)'),
    ('SEED-P102', '刘基地', 0, '19900000102', 'liujidi.example@example.test',
     (SELECT id FROM hros_department WHERE serial_no = 'SEED-ZQ' AND deleted = FALSE),
     NULL, 2, DATE '2026-02-09', 0, DATE '2026-02-09', '演示: 基地员工 (肇庆基地)');

-- ---------- 六基地档案 (一一挂 V163 演示树边界节点) ----------
-- name 自有列 (V221 NOT NULL): 回填语义同迁移 — 挂接节点名, 缺位回退编码
INSERT INTO base_info (dept_id, code, name, status, remark)
SELECT d.id, x.code, COALESCE(d.name, x.code), 1, x.remark
  FROM (VALUES ('SEED-ZJK', 'BASE-001', '保密交付基地'),
               ('SEED-CZ',  'BASE-002', ''),
               ('SEED-BJ',  'BASE-003', ''),
               ('SEED-JH',  'BASE-004', ''),
               ('SEED-MA',  'BASE-005', ''),
               ('SEED-ZQ',  'BASE-006', '演示: 含任务样例')) AS x(serial_no, code, remark)
  JOIN hros_department d ON d.serial_no = x.serial_no AND d.deleted = FALSE
 WHERE NOT EXISTS (SELECT 1 FROM base_info b WHERE b.dept_id = d.id AND b.deleted = FALSE);

-- ---------- 演示任务 ×3 (一任务一组合, V233 形状; 项目 id 引 project.sql 播种) ----------
INSERT INTO base_task (project_id, base_id, title, status, daily_allowance, leader_emp_id, leader_name, remark,
    data_type, unit, stage, floor_qty)
SELECT p.id, b.id, NULL, 1, 60.00,
       (SELECT id FROM hros_employee WHERE emp_name = '张三' AND deleted = FALSE), '张三',
       '演示: 双任务组合 + 两名成员 + 日报样例',
       '语音转写', '条', '标注', 80.00
  FROM prj_project p, base_info b
 WHERE p.id = 1 AND p.deleted = FALSE
   AND b.code = 'BASE-002' AND b.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM base_task t
                    WHERE t.project_id = p.id AND t.base_id = b.id AND t.deleted = FALSE
                      AND COALESCE(t.data_type, '') = '语音转写'
                      AND COALESCE(t.unit, '') = '条' AND COALESCE(t.stage, '') = '标注');

-- 第二组合拆分任务 (照 V233 克隆语义: 同项目×基地, 组合不同)
INSERT INTO base_task (project_id, base_id, title, status, daily_allowance, leader_emp_id, leader_name, remark,
    data_type, unit, stage, floor_qty)
SELECT p.id, b.id, NULL, 1, 60.00,
       (SELECT id FROM hros_employee WHERE emp_name = '张三' AND deleted = FALSE), '张三',
       '演示: 拆分组合任务 (一任务一组合)',
       '短视频分类', '条', '标注', 100.00
  FROM prj_project p, base_info b
 WHERE p.id = 1 AND p.deleted = FALSE
   AND b.code = 'BASE-002' AND b.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM base_task t
                    WHERE t.project_id = p.id AND t.base_id = b.id AND t.deleted = FALSE
                      AND COALESCE(t.data_type, '') = '短视频分类'
                      AND COALESCE(t.unit, '') = '条' AND COALESCE(t.stage, '') = '标注');

INSERT INTO base_task (project_id, base_id, title, status, daily_allowance, leader_emp_id, leader_name, remark,
    data_type, unit, stage, floor_qty)
SELECT p.id, b.id, NULL, 1, 50.00,
       (SELECT id FROM hros_employee WHERE emp_name = '李四' AND deleted = FALSE), '李四',
       '演示: 单组合任务',
       '关键帧抽取', '帧', '数据采集', 50.00
  FROM prj_project p, base_info b
 WHERE p.id = 5 AND p.deleted = FALSE
   AND b.code = 'BASE-006' AND b.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM base_task t
                    WHERE t.project_id = p.id AND t.base_id = b.id AND t.deleted = FALSE
                      AND COALESCE(t.data_type, '') = '关键帧抽取'
                      AND COALESCE(t.unit, '') = '帧' AND COALESCE(t.stage, '') = '数据采集');

-- ---------- 成员样例 (基地演示员工 + V103 演示员工; join_date 挂上; 拆分任务同挂) ----------
INSERT INTO base_task_member (task_id, emp_id, emp_name, join_date, quit_date)
SELECT t.id, e.id, e.emp_name, DATE '2026-10-01', NULL
  FROM base_task t, hros_employee e
 WHERE t.project_id = 1 AND t.deleted = FALSE
   AND e.emp_no IN ('SEED-P101', 'SEED-P001') AND e.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM base_task_member m
                    WHERE m.task_id = t.id AND m.emp_id = e.id AND m.deleted = FALSE);

INSERT INTO base_task_member (task_id, emp_id, emp_name, join_date, quit_date)
SELECT t.id, e.id, e.emp_name, DATE '2026-10-01', NULL
  FROM base_task t, hros_employee e
 WHERE t.project_id = 5 AND t.deleted = FALSE
   AND e.emp_no IN ('SEED-P102') AND e.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM base_task_member m
                    WHERE m.task_id = t.id AND m.emp_id = e.id AND m.deleted = FALSE);

-- ---------- 日报样例 (近 14 天 × 成员 × 任务组合; 保底上下浮动, 出超额可演) ----------
INSERT INTO base_task_daily (task_id, emp_id, emp_name, report_date, qty)
SELECT m.task_id, m.emp_id, m.emp_name, d.day,
       CASE t.data_type
         WHEN '语音转写'   THEN 70 + (extract(day from d.day)::int % 5) * 15
         WHEN '短视频分类' THEN 90 + (extract(day from d.day)::int % 4) * 20
         ELSE 0 END
  FROM base_task t
  JOIN base_task_member m ON m.task_id = t.id AND m.deleted = FALSE
  CROSS JOIN LATERAL (SELECT generate_series(CURRENT_DATE - 13, CURRENT_DATE, INTERVAL '1 day')::date AS day) d
 WHERE t.project_id = 1 AND t.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM base_task_daily x
                    WHERE x.task_id = m.task_id AND x.emp_id = m.emp_id
                      AND x.report_date = d.day AND x.deleted = FALSE);

INSERT INTO base_task_daily (task_id, emp_id, emp_name, report_date, qty)
SELECT m.task_id, m.emp_id, m.emp_name, d.day,
       40 + (extract(day from d.day)::int % 6) * 10
  FROM base_task t
  JOIN base_task_member m ON m.task_id = t.id AND m.deleted = FALSE
  CROSS JOIN LATERAL (SELECT generate_series(CURRENT_DATE - 13, CURRENT_DATE, INTERVAL '1 day')::date AS day) d
 WHERE t.project_id = 5 AND t.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM base_task_daily x
                    WHERE x.task_id = m.task_id AND x.emp_id = m.emp_id
                      AND x.report_date = d.day AND x.deleted = FALSE);

COMMIT;