-- =====================================================================
-- V331__ai_project_batch.sql — AI 项目预检与批量创建 (刀3 §3.3; 原起号 V330, 并 main 撞资产公共标记 V330 让号)
--   ai_idempotency_key: batch-create 幂等键占位/响应快照; ai_audit_log: AI 专项审计行。
--   两表只追加语义 (审计/快照不物理删), 审计行独立事务提交不随业务回滚。
-- =====================================================================

CREATE TABLE ai_idempotency_key (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       BIGINT       NOT NULL,
    idem_key      VARCHAR(100) NOT NULL,
    request_hash  CHAR(64)     NOT NULL,
    response_json TEXT,
    created_by    BIGINT,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by    BIGINT,
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted       BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_ai_idempotency_user_key ON ai_idempotency_key (user_id, idem_key);
COMMENT ON TABLE ai_idempotency_key IS 'AI 批量创建幂等键: (user_id, idem_key) 唯一, response_json 空=处理中占位';
COMMENT ON COLUMN ai_idempotency_key.user_id IS '调用密钥所属账号 (sys_user.id)';
COMMENT ON COLUMN ai_idempotency_key.idem_key IS 'Idempotency-Key 请求头值 (≤100 字)';
COMMENT ON COLUMN ai_idempotency_key.request_hash IS '请求体规范 JSON 的 SHA-256 十六进制 (64 位)';
COMMENT ON COLUMN ai_idempotency_key.response_json IS '首次成功响应的原文快照 (重放逐字节返回; 空=处理中)';

CREATE TABLE ai_audit_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       BIGINT       NOT NULL,
    key_id        BIGINT       NOT NULL,
    source        VARCHAR(32)  NOT NULL,
    trace_id      VARCHAR(64)  NOT NULL,
    operation     VARCHAR(64)  NOT NULL,
    params        JSONB        NOT NULL DEFAULT '{}'::jsonb,
    result_status VARCHAR(32)  NOT NULL,
    result_code   VARCHAR(32)  NOT NULL,
    error_reason  VARCHAR(500),
    biz_codes     JSONB        NOT NULL DEFAULT '[]'::jsonb,
    created_by    BIGINT,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by    BIGINT,
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted       BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_ai_audit_log_user ON ai_audit_log (user_id, created_at DESC);
CREATE INDEX idx_ai_audit_log_trace ON ai_audit_log (trace_id);
COMMENT ON TABLE ai_audit_log IS 'AI 接口专项审计 (预览/批量/核验; 脱敏参数, 不存密钥明文/原始指令/文件)';
COMMENT ON COLUMN ai_audit_log.user_id IS '真实账号 (sys_user.id)';
COMMENT ON COLUMN ai_audit_log.key_id IS '密钥行 id (ai_api_key.id)';
COMMENT ON COLUMN ai_audit_log.source IS '来源标识 (AI_HTTP_V1)';
COMMENT ON COLUMN ai_audit_log.trace_id IS '链路追踪号 (响应 traceId 同源)';
COMMENT ON COLUMN ai_audit_log.operation IS '操作名 (projects.preview / projects.batch-create / projects.get)';
COMMENT ON COLUMN ai_audit_log.params IS '脱敏业务参数 (仅计数或项目编号)';
COMMENT ON COLUMN ai_audit_log.result_status IS '外层信封状态 (SUCCESS/PARTIAL_SUCCESS/NEEDS_INPUT/FORBIDDEN/FAILED)';
COMMENT ON COLUMN ai_audit_log.result_code IS '外层信封码 (OK/AI-xxxx)';
COMMENT ON COLUMN ai_audit_log.error_reason IS '首条问题固定句或异常类名 (≤500 字)';
COMMENT ON COLUMN ai_audit_log.biz_codes IS '成功业务编号列表 (成功创建的 projectCode / 查询到的 code)';
