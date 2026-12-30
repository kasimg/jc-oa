-- =====================================================================
-- V285__bank_list_enrich.sql — 银行列表字典补齐常见银行 (20 家)
--   * 只补缺行: sys_dict_type 缺类型则建, sys_dict_data 按同 label 是否存在逐条判定;
--     现有行的名称/排序/启停状态一律不动 (老库与种子漂移的 5 家也在此回补)。
--   * 新行排序 = 现有最大 dict_sort + 序位×10; 词面与 server/db/seed/system.sql、
--     web/src/data/system.seed.ts 同批 (六大行 + 十二家全国性股份制 + 江苏银行/农商银行)。
--   * 幂等: WHERE NOT EXISTS 兜人工预置/回填缺口, 重复执行零副作用。
-- =====================================================================

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
SELECT '银行列表', 'bankList', 0, '银行账户开户行'
WHERE NOT EXISTS (
    SELECT 1 FROM sys_dict_type WHERE dict_type = 'bankList' AND deleted = FALSE
);

INSERT INTO sys_dict_data (dict_type, dict_label, dict_value, dict_sort, status)
SELECT 'bankList', m.label, m.label,
       COALESCE((SELECT MAX(dict_sort) FROM sys_dict_data WHERE dict_type = 'bankList'), 0)
           + row_number() OVER (ORDER BY m.ord) * 10,
       0
FROM (VALUES
    ('工商银行', 1), ('建设银行', 2), ('江苏银行', 3), ('浦发银行', 4), ('招商银行', 5),
    ('农商银行', 6), ('中国银行', 7), ('交通银行', 8), ('农业银行', 9), ('邮储银行', 10),
    ('中信银行', 11), ('兴业银行', 12), ('民生银行', 13), ('光大银行', 14), ('平安银行', 15),
    ('华夏银行', 16), ('广发银行', 17), ('浙商银行', 18), ('渤海银行', 19), ('恒丰银行', 20)
) AS m(label, ord)
WHERE NOT EXISTS (
    SELECT 1 FROM sys_dict_data d
    WHERE d.dict_type = 'bankList' AND d.dict_label = m.label AND d.deleted = FALSE
);