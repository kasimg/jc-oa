-- =====================================================================
-- V126__hros_department_manning_backfill.sql
--   组织骨架层段4: 部门单值编制回填 (双粒度收口)
--
--   hros_department.manning = 该部门未删编制行 (hros_department_headcount.budget) 合计;
--   没有编制行的部门回填 0。旧「部门 × 职级」表保留不动, 本脚本只把旧行名额汇总到部门列。
--
--   版本号更正: V125 列注释写「回填见 V127」, 但按实际迁移顺序本脚本是 V126;
--   V125 已应用 (Flyway checksum 锁定) 不再回改, 以本脚本序号为准。
-- =====================================================================

UPDATE hros_department d
SET manning = COALESCE((
    SELECT SUM(h.budget)
    FROM hros_department_headcount h
    WHERE h.department_id = d.id
      AND h.deleted = FALSE
), 0)
WHERE d.deleted = FALSE;
