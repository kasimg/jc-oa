-- =====================================================================
-- V284__sal_value_kind_absent_leave_prorate.sql — 扣款补项刀 (方案 D3/D4/D12)
--   hros_sal_item.value_kind 值域扩两码: 14 旷工扣除 / 15 离职折算扣款。
--   不播种系统项、不自动挂模板 (D12: 模板放什么项是一贯做法, 正式模板上线时才建)。
--   口径: 只换 CHECK 值域; 存量行零漂移。
-- =====================================================================

ALTER TABLE hros_sal_item DROP CONSTRAINT IF EXISTS hros_sal_item_value_kind_check;
ALTER TABLE hros_sal_item ADD CONSTRAINT hros_sal_item_value_kind_check
    CHECK (value_kind IN (1, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15));
