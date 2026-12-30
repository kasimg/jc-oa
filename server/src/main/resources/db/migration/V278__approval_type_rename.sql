-- =====================================================================
-- V278__approval_type_rename.sql — 审批流程名与企微对齐 (审批表单与流程整理 v4 D5):
--   * 六个保留型改名 (名称以企微为准; 名称全局单源 = 代码枚举
--     ApprovalTypeEnum/ApprovalComponentEnum, 库行按 form_type 同步):
--       2 转正 → 转正申请 / 3 离职 → 离职申请 / 10 公出 → 外出 /
--       13 补卡 → 打卡补卡 / 40 资产领用 → 物品领用 / 43 资产维修 → 物品维修。
--   * 只动预设行的活标签 name; component/remark/ext 不变。历史单类型列回显
--     随行名 (行保留, 不迁移历史单据)。
--   * 幂等: 六条 UPDATE 均按 form_type 圈行, 重跑零副作用。
-- =====================================================================

UPDATE hros_approval_custom_type SET name = '转正申请' WHERE form_type = 2;
UPDATE hros_approval_custom_type SET name = '离职申请' WHERE form_type = 3;
UPDATE hros_approval_custom_type SET name = '外出' WHERE form_type = 10;
UPDATE hros_approval_custom_type SET name = '打卡补卡' WHERE form_type = 13;
UPDATE hros_approval_custom_type SET name = '物品领用' WHERE form_type = 40;
UPDATE hros_approval_custom_type SET name = '物品维修' WHERE form_type = 43;