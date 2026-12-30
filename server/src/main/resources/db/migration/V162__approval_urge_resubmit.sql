-- =====================================================================
-- V162__approval_urge_resubmit.sql — 审批刀0: 催办 + 驳回重提 (2026-10-27)
--
--   * hros_approval_form 补 resubmit_from_id: 「已驳回」单由发起人重新提交时产生
--     新单, 新单指回旧单 (路由按当前配置现解析, 旧单留痕原样保留 —— 驳回即终局
--     不变, 重提是新单不是复活); 空 = 正常发起。
--   * 催办 (urge) 无 schema 变更: 留痕即 sys_message 落库 (照 FlowUrgeService 先例)。
-- =====================================================================

ALTER TABLE hros_approval_form
    ADD COLUMN resubmit_from_id BIGINT;
COMMENT ON COLUMN hros_approval_form.resubmit_from_id IS '重提来源单 id (V162 驳回单重新提交的新单指回旧单; 正常发起为空)';
