-- =====================================================================
-- V237__approval_emp_tag_cond_seed.sql — 员工标签种子 (刀2 empTag 条件维配套)
--   演示标签两枚 + seed_apr01 绑「高管」: 刀3-6 录入 22 条流程的标签分支素材
--   (原站「申请人 ∈ 指定几个人」口径折算为标签), 画布演示可真命中。
--   幂等: 标签按名唯一索引 (uk_hros_employee_label_name) WHERE NOT EXISTS 防重;
--   绑定按 (label_id, employee_id) 唯一 WHERE NOT EXISTS。仅插演示数据零 schema。
-- =====================================================================

INSERT INTO hros_employee_label (label_name, disabled, employee_number)
SELECT '高管', false, 0
WHERE NOT EXISTS (SELECT 1 FROM hros_employee_label
                   WHERE label_name = '高管' AND deleted = FALSE);

INSERT INTO hros_employee_label (label_name, disabled, employee_number)
SELECT '财务负责', false, 0
WHERE NOT EXISTS (SELECT 1 FROM hros_employee_label
                   WHERE label_name = '财务负责' AND deleted = FALSE);

INSERT INTO hros_emp_label_rel (label_id, employee_id)
SELECT l.id, e.id
  FROM hros_employee_label l
  JOIN hros_employee e ON e.deleted = FALSE AND e.sys_user_id =
       (SELECT id FROM sys_user WHERE username = 'seed_apr01')
 WHERE l.label_name = '高管' AND l.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM hros_emp_label_rel r
                    WHERE r.label_id = l.id AND r.employee_id = e.id AND r.deleted = FALSE);
