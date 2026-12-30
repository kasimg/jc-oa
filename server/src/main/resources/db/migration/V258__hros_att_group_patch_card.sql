-- =====================================================================
-- V258__hros_att_group_patch_card.sql — 打卡解禁线刀① G11 「按组补卡上限」
--   依据 docs/任务计划-考勤规则对齐-2026-11-14.md §3.3 数据形状:
--   考勤组扩补卡配置 (列, 照 hros_leave_type.ext 先例) —— 全局参数 oa.attendance.patch-card-monthly-limit
--   保留为兜底 (组未配 = 全局值); 0 = 不限; 人事补录不受限。
--   patch_card_days: 可补天数窗口 (只能补最近 N 天内的卡), NULL = 不限制。
--   本迁移纯加列, 存量行取 NULL 表示「跟随全局参数」, 行为与迁移前一致。
-- =====================================================================

ALTER TABLE hros_att_group
    ADD COLUMN patch_card_monthly_limit INTEGER,
    ADD COLUMN patch_card_days INTEGER;

COMMENT ON COLUMN hros_att_group.patch_card_monthly_limit IS
    '补卡每月次数上限 (NULL = 跟随全局参数 oa.attendance.patch-card-monthly-limit; 0 = 不限)';
COMMENT ON COLUMN hros_att_group.patch_card_days IS
    '可补天数窗口 (只能补最近 N 个自然日内的卡; NULL = 不限制)';
