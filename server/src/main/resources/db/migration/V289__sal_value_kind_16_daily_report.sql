-- =====================================================================
-- V289__sal_value_kind_16_daily_report.sql — 计算类型 16「日报扣款」值域放宽
--   V284 停在 1、3~15；日报结算刀 (V287–V289) 加类型 16 (PayrollItemValueKindEnum.DAILY_REPORT_DEDUCT)，
--   hros_sal_item.value_kind 的 CHECK 须同步扩到 16（照 V284 让号先例，DROP + ADD 同形）。
-- =====================================================================

ALTER TABLE hros_sal_item DROP CONSTRAINT IF EXISTS hros_sal_item_value_kind_check;
ALTER TABLE hros_sal_item ADD CONSTRAINT hros_sal_item_value_kind_check
    CHECK (value_kind IN (1, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16));