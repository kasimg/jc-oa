-- V185 · 企业档法人证件有效期回填 (2026-10-30, 门户完善信息分区重构/法人证件并轨刀)
-- 并轨甲案: 企业表单「负责人证件有效期」(person_id_expiry) 退役, legal_id_expiry (V183)
-- 顶替它进材料过期闸 (OaExpiryUtils 企业分支改读 legal_id_expiry)。存量企业行把
-- person_id_expiry 拷进 legal_id_expiry (只填空、跳过 1970 未填哨兵), 闸与展示无缝切换;
-- 个人档 person_id_* 语义不变, 不动。
UPDATE sup_supplier
SET legal_id_expiry = person_id_expiry
WHERE team_type = 1
  AND legal_id_expiry IS NULL
  AND person_id_expiry IS NOT NULL
  AND person_id_expiry <> DATE '1970-01-01';

COMMENT ON COLUMN sup_supplier.legal_id_expiry IS '法人证件有效期 → 前端 legalIdExp (可空; V183 OCR 识别回填目标; V185 起企业档材料过期闸取本列, 个人档仍取 person_id_expiry)';
