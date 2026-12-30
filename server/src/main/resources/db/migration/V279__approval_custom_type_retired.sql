-- =====================================================================
-- V279__approval_custom_type_retired.sql — 流程退役 (审批表单与流程整理 v4 D9/D10):
--   * hros_approval_custom_type + retired: 退役闸 —— 只影响流程设计清单与发起下拉
--     的可见性 (行保留, 历史单据/审批链/回写/模块内入口全部不动), 不物理删行。
--     与 enabled (停用) / apply_hidden (停发) 语义独立。
--   * 11 条企微近 3 年无发起记录的流程置 retired=true:
--     内置 1 录用 / 4 调岗 / 30 调班 / 32 销假 / 41 资产租借 / 42 资产归还 /
--     44 资产报废 / 100 入职定薪 / 101 薪资调整 / 103 薪资发放; 自建 2125 合同审批。
--   * 提交口不读 retired (ApprovalFactory 只消费 enabledExists/内置日期闸) ——
--     资产/人事/薪酬/考勤模块内发起与退役型直调 apply 照旧建单 (v4 T14 负例)。
--   * 幂等: 列随迁移一次性落库; UPDATE 按 form_type 圈行 (2125 无行时零命中)。
-- =====================================================================

ALTER TABLE hros_approval_custom_type ADD COLUMN retired BOOLEAN NOT NULL DEFAULT FALSE;
COMMENT ON COLUMN hros_approval_custom_type.retired IS
    '流程退役 (只从流程设计清单与发起清单隐藏; 行保留, 历史单据/审批链/回写/模块入口不动; 与 enabled/apply_hidden 语义独立)';

UPDATE hros_approval_custom_type SET retired = TRUE
 WHERE form_type IN (1, 4, 30, 32, 41, 42, 44, 100, 101, 103, 2125);