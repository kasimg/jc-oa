-- =====================================================================
-- V286__team_cat_add_collect_label.sql — 团队分类字典补「采集+标注团队」
--   * 只补缺行: sys_dict_type 缺类型则建, sys_dict_data 按同 label 是否存在判定;
--     现有行的名称/排序/启停状态一律不动 (老库手工加过则自动跳过)。
--   * 新行排序 = 现有最大 dict_sort + 10; 词面与 server/db/seed/system.sql、
--     web/src/data/system.seed.ts 同批。
--   * 幂等: WHERE NOT EXISTS 兜人工预置, 重复执行零副作用。
-- =====================================================================

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
SELECT '团队分类', 'teamCat', 0, '供应商团队分类'
WHERE NOT EXISTS (
    SELECT 1 FROM sys_dict_type WHERE dict_type = 'teamCat' AND deleted = FALSE
);

INSERT INTO sys_dict_data (dict_type, dict_label, dict_value, dict_sort, status)
SELECT 'teamCat', '采集+标注团队', '采集+标注团队',
       COALESCE((SELECT MAX(dict_sort) FROM sys_dict_data WHERE dict_type = 'teamCat'), 0) + 10,
       0
WHERE NOT EXISTS (
    SELECT 1 FROM sys_dict_data d
    WHERE d.dict_type = 'teamCat' AND d.dict_label = '采集+标注团队' AND d.deleted = FALSE
);