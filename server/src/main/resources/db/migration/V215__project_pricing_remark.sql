-- V215 · 计价配置备注栏 (2026-11-04, 计价备注刀 feat/kasim-pricing-remark-1104)
-- 客户侧计价行选填备注: 前端 textarea maxlength 500, DTO @Size(max=500) 同闸。
-- 供应商侧条目 (supplier_id 非空) 无编辑入口不写此列; 价格区间的短备注仍走 ranges JSONB 内嵌 note, 不合流。
ALTER TABLE prj_pricing ADD COLUMN remark VARCHAR(500);

COMMENT ON COLUMN prj_pricing.remark IS '备注 (客户侧行选填 ≤500 字; V215, 供应商侧条目不写)';
