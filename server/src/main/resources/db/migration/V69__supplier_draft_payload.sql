-- =====================================================================
-- V63 · 丙4 供应商保存草稿 (2026-10-19 批丙)
-- sup_supplier 加 draft_payload jsonb (NULL 缺省): 抽屉「保存草稿」整份草稿快照
-- (标量/联系人/账户/附件引用, 形状 = /change-submit 请求体), 跳过全部校验;
-- 只写本列, 不碰主档字段与 status; 变更提交成功即清空 (置 NULL)。
-- ---------------------------------------------------------------------
-- 手动重放参考 (仅 dev 库 flyway 失步时):
--   delete from flyway_schema_history where version = '63';
--   然后重启 8083 让整文件重放 —— 本文件幂等 (IF NOT EXISTS)。
-- =====================================================================

ALTER TABLE sup_supplier ADD COLUMN IF NOT EXISTS draft_payload JSONB;
COMMENT ON COLUMN sup_supplier.draft_payload IS '抽屉未提交草稿全量快照 (V63 丙4, 形状=/change-submit 请求体; NULL=无草稿; 提交成功即清)';
