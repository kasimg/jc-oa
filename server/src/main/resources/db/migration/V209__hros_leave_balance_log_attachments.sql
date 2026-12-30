-- =====================================================================
-- V209__hros_leave_balance_log_attachments.sql — 手动调整附件 (配给刀②)
--   hros_leave_balance_log.attachments JSONB: 人工调整佐证 (社保权益单等), append-only 纪律不变。
--   形状对齐审批附件元数据快照: [{id,name,path}] (写侧 OaJsonb 序列化, 读侧留痕展示)。
-- =====================================================================

ALTER TABLE hros_leave_balance_log
    ADD COLUMN attachments JSONB;
COMMENT ON COLUMN hros_leave_balance_log.attachments IS '手动调整佐证附件 [{id,name,path}] (审批回写/自动配给恒空)';
