-- 薪资统计列刀 V268: 计算类型扩 13「统计(合计)」——行级统计列, 求和指定源项目 (纯展示列)
ALTER TABLE hros_sal_item DROP CONSTRAINT IF EXISTS hros_sal_item_value_kind_check;
ALTER TABLE hros_sal_item ADD CONSTRAINT hros_sal_item_value_kind_check
    CHECK (value_kind IN (1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13));
