-- =====================================================================
-- V488__sal_item_full_attend_deduct_rename.sql — 薪资项目 kind 7 改名 (2026-12-31)
--   背景: V230 播种的 kind 7 系统项目名为「日报及迟到早退扣款」, V287 已把计算类型文本
--   改名为「全勤奖扣除」(日报扣款独立 kind 16)。本迁移把各区/基地未删的 kind 7 同名项目
--   名统一改为「全勤奖扣除」。
--   同区/base 已有同名未删项时跳过 (uk_hros_sal_item_name 冲突保护, 不阻断部署);
--   历史快照 (monthly/payslip/slip_row item_values 的 itemName) 不改, 旧单据保留旧名,
--   计算与导出按 itemId 取数。
-- =====================================================================

UPDATE hros_sal_item old
   SET name = '全勤奖扣除', updated_at = now()
 WHERE old.name = '日报及迟到早退扣款'
   AND old.value_kind = 7
   AND old.deleted = FALSE
   AND NOT EXISTS (
       SELECT 1
         FROM hros_sal_item dup
        WHERE dup.zone = old.zone
          AND COALESCE(dup.base_id, 0) = COALESCE(old.base_id, 0)
          AND dup.name = '全勤奖扣除'
          AND dup.deleted = FALSE
   );