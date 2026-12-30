-- =====================================================================
-- V140__hros_personnel_entry_token.sql — 入职登记表自助填报 (token 链接机制)
--
--   原站只观测到入职登记表的字段配置 (v1/entry_sign/field_list), 提交体与链接发放口径
--   未观测; 本仓按 B 档自拟, 并在 deliver 台账登记为「自拟实现」:
--   * 每位待入职候选人生成一条 token 链接 (7 天有效), 门户匿名打开即可填报;
--   * 提交后 payload 以 JSON 文本存本表, 重复提交拒绝; HR 端读提交结果;
--   * 提交只回写 hros_employee 既有列, 不改 work_status (确认入职仍走原状态机)。
-- =====================================================================

CREATE TABLE hros_entry_token (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id      BIGINT NOT NULL,
    token            VARCHAR(64) NOT NULL,
    expires_at       TIMESTAMPTZ NOT NULL,
    submitted_at     TIMESTAMPTZ,
    submitted_payload TEXT,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_entry_token_token ON hros_entry_token (token) WHERE deleted = FALSE;
CREATE INDEX idx_hros_entry_token_employee ON hros_entry_token (employee_id) WHERE deleted = FALSE;
COMMENT ON TABLE hros_entry_token IS '入职登记表自助填报 token (一次性提交, 7 天有效; 提交体存 JSON 文本)';
COMMENT ON COLUMN hros_entry_token.submitted_payload IS '提交内容 JSON: {fields:{...}, blockRows:{"5":[{...}]}}';
COMMENT ON COLUMN hros_entry_token.expires_at IS '链接过期时刻 (过期后不可再提交, HR 可重发生成新链接)';
