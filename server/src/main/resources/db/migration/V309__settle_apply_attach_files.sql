-- =====================================================================
-- V309__settle_apply_attach_files.sql — 结算申请发起附件 (2026-12-17)
--   发起/草稿/重提可带整批共用附件 (至多 5 个), 批内每张各存同一份;
--   历史行 (无附件) 默认 [] 读侧空表, 不做回填。
-- =====================================================================

ALTER TABLE settle_apply ADD COLUMN attach_files JSONB NOT NULL DEFAULT '[]'::jsonb;
COMMENT ON COLUMN settle_apply.attach_files IS '申请附件 [{id,name,size,type,path,at,by}] (at/by 服务端盖章; 整批共用一份, 上限见 SettleConstants.ATTACH_MAX)';
