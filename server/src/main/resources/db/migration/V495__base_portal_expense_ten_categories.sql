-- =====================================================================
-- V495__base_portal_expense_ten_categories.sql — 基地门户补齐固定 10 项支出分类种子 (ticket 09)
--   * 在 V469 预设 8 项基础上幂等补齐「自营工资支出」与「常规工资支出」
--   * 「自营工资支出」：仅由月度计薪单/发薪批自动归集，禁止手动发起审批；允许第二条线微调
--   * 「常规工资支出」：开放发起审批与第二条线微调
-- =====================================================================

INSERT INTO base_expense_category (name, sort_num, enabled, preset)
SELECT v.name, v.sort_num, TRUE, TRUE
  FROM (VALUES
      ('自营工资支出', 5),
      ('常规工资支出', 8)
  ) AS v(name, sort_num)
 WHERE NOT EXISTS (
     SELECT 1 FROM base_expense_category c
      WHERE c.name = v.name AND c.deleted = FALSE
 );

INSERT INTO sys_dict_data (dict_type, dict_label, dict_value, dict_sort, status)
SELECT 'base_expense_category', v.name, v.name, v.sort_num, 0
  FROM (VALUES
      ('自营工资支出', 5),
      ('常规工资支出', 8)
  ) AS v(name, sort_num)
 WHERE NOT EXISTS (
     SELECT 1 FROM sys_dict_data d
      WHERE d.dict_type = 'base_expense_category'
        AND d.dict_label = v.name
        AND d.deleted = FALSE
 );
