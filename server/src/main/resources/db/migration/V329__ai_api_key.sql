-- =====================================================================
-- V329__ai_api_key.sql — AI 接入个人 API 密钥 (刀1 §3.3; 原起号 V328, 并 main 撞 settle_biz_reject_point 让号)
--   明文只此一次, 表内只存 SHA-256 摘要; 撤销 = revoked_at 置时刻, 不物理删。
-- =====================================================================

CREATE TABLE ai_api_key (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id      BIGINT       NOT NULL,
    name         VARCHAR(50)  NOT NULL,
    key_digest   CHAR(64)     NOT NULL,
    expires_at   TIMESTAMPTZ  NOT NULL,
    last_used_at TIMESTAMPTZ,
    revoked_at   TIMESTAMPTZ,
    created_by   BIGINT,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by   BIGINT,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted      BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_ai_api_key_digest ON ai_api_key (key_digest);
CREATE INDEX idx_ai_api_key_user ON ai_api_key (user_id);
COMMENT ON TABLE ai_api_key IS 'AI 接入个人 API 密钥 (只存摘要, 明文仅创建响应展示一次)';
COMMENT ON COLUMN ai_api_key.user_id IS '密钥所属账号 (sys_user.id)';
COMMENT ON COLUMN ai_api_key.name IS '展示名称 (必填, ≤50 字)';
COMMENT ON COLUMN ai_api_key.key_digest IS '明文全文 SHA-256 小写十六进制 (64 位)';
COMMENT ON COLUMN ai_api_key.expires_at IS '有效期至';
COMMENT ON COLUMN ai_api_key.last_used_at IS '最近使用时间 (每次认人成功刷新)';
COMMENT ON COLUMN ai_api_key.revoked_at IS '撤销时间 (空 = 未撤销)';
