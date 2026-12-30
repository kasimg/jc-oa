-- V183 · 供应商法人身份证有效期 (原号 V181 让号给打卡活体刀; 让号纪律) (2026-10-30, OCR 识别填表刀)
-- 法人身份证国徽面的识别回填目标列 (身份证背面有有效期, 正面只有姓名+证号)。
-- 可空 date: 不挂企业必填校验、不挂 license_expiry 那套「过期停登录」联动 ——
-- 先把识别结果有处落, 机制联动留独立刀。
ALTER TABLE sup_supplier ADD COLUMN legal_id_expiry date;

COMMENT ON COLUMN sup_supplier.legal_id_expiry IS '法人身份证有效期 → 前端 legalIdExp (可空; V183 OCR 识别回填目标, 不联动停登录)';
