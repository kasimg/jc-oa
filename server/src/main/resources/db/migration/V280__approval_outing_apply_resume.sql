-- =====================================================================
-- V280__approval_outing_apply_resume.sql — 外出恢复发起 (审批表单与流程整理 v4 D13/切片 E):
--   * 10 号「外出」(V278 已改名) 解除停发: apply_hidden 回 FALSE, 发起下拉重新出现,
--     直调提交口不再拒 APR-1134。
--   * 前置已满足: 10 号默认分支「申请人自选 + 抄送自选追加」的互斥误拦已由
--     fix/审批抄送追加互斥-1126 收窄 (抄送侧放行) 并入 main; 复跑
--     ApprovalAppendScopeFlowTest 默认分支用例通过后才落本迁移。
--   * 幂等: 按 form_type 圈行, 重跑零副作用。
-- =====================================================================

UPDATE hros_approval_custom_type SET apply_hidden = FALSE WHERE form_type = 10;