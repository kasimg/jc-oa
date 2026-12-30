-- =====================================================================
-- V307__settle_line_queue_pricing_remark.sql — 结算明细队列与计价备注快照 (2026-12-16)
--   发起结算时展示并落库计价组合行的队列 / 备注, 辅助发起人选择;
--   结算申请详情 / 结算单单据行 / Word 打印件同源吃快照 (后续改计价配置不漂历史单)。
--   历史行 (无快照) 两列 NULL, 读侧按空串展示; 不做回填。
-- =====================================================================

ALTER TABLE settle_apply_line ADD COLUMN queue VARCHAR(100);
COMMENT ON COLUMN settle_apply_line.queue IS '队列快照 (提交时取自计价组合行 prj_pricing.queue)';

ALTER TABLE settle_apply_line ADD COLUMN pricing_remark VARCHAR(500);
COMMENT ON COLUMN settle_apply_line.pricing_remark IS '计价备注快照 (提交时取自组合行 prj_pricing.remark; 区别于行备注 remark)';
