-- =====================================================================
-- V334__settle_customer_pricing_key.sql — 客户对账改版 (2026-12-22 §3.3): 计价行键快照
--   * 新粒度: 一行 = 一条计价行 (客户环节 × 数据类型 × 单位 × 队列 × 计价备注), pricing_key
--     存 5 元组去空白 JSON 数组串; 保存时同组多执行环节组合行归并一行 (首组合行/首环节快照)
--   * 存量旧行 (pricing_key NULL) 不回填: 读侧按 5 元组归并 Σqty/Σamount 兼容, 再保存即归一
-- =====================================================================

ALTER TABLE settle_customer_line ADD COLUMN pricing_key TEXT;
COMMENT ON COLUMN settle_customer_line.pricing_key IS '计价行键快照 (客户环节+数据类型+单位+队列+计价备注 的 JSON 数组串; 新粒度一行=一计价行; 存量旧行 NULL 读侧按 5 元组归并兼容)';
